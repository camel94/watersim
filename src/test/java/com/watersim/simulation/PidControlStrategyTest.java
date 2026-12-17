package com.watersim.simulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// PID 제어기 확인 테스트
// "제어기 + 물탱크"를 직접 연결해서 수위가 목표로 수렴하는지도 확인한다
class PidControlStrategyTest {

    private static final double PUMP = 60.0;

    @Test
    @DisplayName("출력은 항상 0 ~ 펌프 최대 유량 범위 안이다")
    void outputAlwaysWithinPumpRange() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);

        for (int level = 0; level <= 1000; level += 50) {
            for (int target = 0; target <= 1000; target += 100) {
                double output = strategy.calculateInflow(level, target, 1.0);
                assertTrue(output >= 0.0 && output <= PUMP, "출력 범위 벗어남: " + output);
            }
        }
    }

    @Test
    @DisplayName("오차가 매우 크면 최대 유량을 낸다")
    void largeErrorGivesMaxOutput() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);

        assertEquals(PUMP, strategy.calculateInflow(0.0, 1000.0, 1.0), 1e-9);
    }

    @Test
    @DisplayName("수위가 목표보다 높으면 유입량은 0이다")
    void levelAboveTargetGivesZero() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);

        assertEquals(0.0, strategy.calculateInflow(900.0, 700.0, 1.0), 1e-9);
    }

    @Test
    @DisplayName("출력이 한계에 걸려 있는 동안에는 적분이 쌓이지 않는다 (anti-windup)")
    void integralDoesNotWindUpWhenSaturated() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);

        // 수위가 안 오르는 상황을 가정하고, 오차가 큰 채로 300초 동안 계산한다
        for (int i = 0; i < 300; i++) {
            strategy.calculateInflow(0.0, 1000.0, 1.0);
        }

        assertEquals(0.0, strategy.getIntegral(), 1e-9);
    }

    @Test
    @DisplayName("수위가 빠르게 오르는 중이면 미분항이 출력을 줄인다")
    void derivativeReducesOutputWhileLevelRising() {
        // 같은 입력을 미분 계수(Kd)만 다르게 해서 비교한다
        PidControlStrategy withD = new PidControlStrategy(6.0, 0.15, 10.0, PUMP);
        PidControlStrategy withoutD = new PidControlStrategy(6.0, 0.15, 0.0, PUMP);

        // 첫 계산은 수위 변화 속도를 알 수 없으므로 둘 다 같다
        withD.calculateInflow(698.0, 700.0, 1.0);
        withoutD.calculateInflow(698.0, 700.0, 1.0);

        // 1초 만에 수위가 0.5L 올랐다 (0.5 L/s 로 오르는 중)
        double outputWithD = withD.calculateInflow(698.5, 700.0, 1.0);
        double outputWithoutD = withoutD.calculateInflow(698.5, 700.0, 1.0);

        assertTrue(outputWithD < outputWithoutD,
                "미분항이 출력을 줄이지 않음: " + outputWithD + " vs " + outputWithoutD);
    }

    @Test
    @DisplayName("계산 간격이 들쭉날쭉해도 수위 변화 속도(미분항)는 같은 값으로 계산된다")
    void derivativeIsNotAffectedByIrregularStepLength() {
        // 적분(Ki)을 0으로 해서 미분항의 영향만 비교한다
        PidControlStrategy regular = new PidControlStrategy(6.0, 0.0, 10.0, PUMP);
        PidControlStrategy irregular = new PidControlStrategy(6.0, 0.0, 10.0, PUMP);

        // 첫 계산은 둘 다 간격 1.0초
        regular.calculateInflow(698.0, 700.0, 1.0);
        irregular.calculateInflow(698.0, 700.0, 1.0);

        // 1초 동안 수위가 0.5L 올랐다. 두 번째 계산의 '이번 간격'만 다르다 (1.0초 vs 0.01초)
        double outputRegular = regular.calculateInflow(698.5, 700.0, 1.0);
        double outputIrregular = irregular.calculateInflow(698.5, 700.0, 0.01);

        // 수위가 변한 시간은 '직전 간격(1.0초)'이므로 두 결과는 같아야 한다
        // (이번 간격으로 나누면 속도가 0.5 -> 50 으로 100배 튀어서 출력이 0 으로 떨어진다)
        assertEquals(outputRegular, outputIrregular, 1e-9);
    }

    @Test
    @DisplayName("일정한 유출 조건에서 목표 수위로 수렴한다")
    void convergesToTarget() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, strategy);

        double maxLevel = 0.0;
        for (int second = 0; second < 1800; second++) {
            tank.step(700.0, 16.0, 1.0); // 샤워 + 설거지가 켜진 상황 (16 L/min)
            maxLevel = Math.max(maxLevel, tank.getLevel());
        }

        assertEquals(700.0, tank.getLevel(), 1.0);       // 30분 뒤 목표와 1L 이내
        assertTrue(maxLevel < 705.0, "오버슈트가 너무 큼: " + maxLevel); // 목표를 5L 넘게 지나치지 않는다
    }

    @Test
    @DisplayName("유출이 갑자기 늘어도 수위가 크게 빠지지 않고 목표로 돌아온다")
    void recoversAfterDisturbance() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);
        TankSimulator tank = new TankSimulator(1000.0, 700.0, PUMP, strategy);

        // 안정된 상태까지 15분
        for (int second = 0; second < 900; second++) {
            tank.step(700.0, 16.0, 1.0);
        }

        // 수도를 모두 켜서 유출이 16 -> 39 L/min 로 늘어난다
        double minLevel = tank.getLevel();
        for (int second = 0; second < 900; second++) {
            tank.step(700.0, 39.0, 1.0);
            minLevel = Math.min(minLevel, tank.getLevel());
        }

        assertTrue(minLevel > 695.0, "수위가 너무 많이 내려감: " + minLevel);
        assertEquals(700.0, tank.getLevel(), 1.0);
    }

    @Test
    @DisplayName("목표 수위가 용량과 같아도 용량을 넘지 않는다")
    void neverExceedsCapacityWhenTargetIsCapacity() {
        PidControlStrategy strategy = new PidControlStrategy(PUMP);
        TankSimulator tank = new TankSimulator(1000.0, 900.0, PUMP, strategy);

        for (int second = 0; second < 1200; second++) {
            tank.step(1000.0, 0.0, 1.0);
            assertTrue(tank.getLevel() <= 1000.0, "용량 초과: " + tank.getLevel());
        }
        assertTrue(tank.getLevel() > 995.0, "목표 근처까지 차지 않음: " + tank.getLevel());
    }
}