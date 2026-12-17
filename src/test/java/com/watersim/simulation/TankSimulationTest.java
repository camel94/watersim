package com.watersim.simulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 수위 계산(유입 - 유출)과 넘침/바닥 방지를 확인하는 테스트
// 제어기 대신 "항상 정해진 값을 요청하는 가짜 제어기"를 넣어서 계산만 따로 확인한다
class TankSimulatorTest {

    private static final double PUMP = 60.0;

    // (수위, 목표, 시간) -> 항상 60 L/min 을 요청하는 가짜 제어기 (람다식)
    private final PumpControlStrategy alwaysMax = (level, target, dt) -> PUMP;
    // 항상 0 을 요청하는 가짜 제어기
    private final PumpControlStrategy alwaysZero = (level, target, dt) -> 0.0;

    @Test
    @DisplayName("유출 없이 펌프가 최대로 켜지면 1초에 1L씩 오른다")
    void levelRisesOneLiterPerSecond() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysMax);

        tank.step(700.0, 0.0, 1.0);

        assertEquals(501.0, tank.getLevel(), 1e-9); // 60 L/min = 1 L/s
    }

    @Test
    @DisplayName("유입 없이 유출만 있으면 수위가 내려간다")
    void levelFallsWhenOnlyOutflow() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysZero);

        tank.step(700.0, 60.0, 1.0);

        assertEquals(499.0, tank.getLevel(), 1e-9);
    }

    @Test
    @DisplayName("수위는 0L 아래로 내려가지 않는다")
    void levelNeverBelowZero() {
        TankSimulator tank = new TankSimulator(1000.0, 0.5, PUMP, alwaysZero);

        tank.step(700.0, 60.0, 1.0); // 1L 빠져나가려 하지만 0.5L 밖에 없다

        assertEquals(0.0, tank.getLevel(), 1e-9);
    }

    @Test
    @DisplayName("용량 직전에 펌프가 켜져도 용량을 넘지 않고, 유입량이 줄어든다")
    void overflowGuardLimitsInflow() {
        TankSimulator tank = new TankSimulator(1000.0, 999.5, PUMP, alwaysMax);

        tank.step(1000.0, 0.0, 1.0);

        assertEquals(1000.0, tank.getLevel(), 1e-9);
        // 0.5L 만 더 들어갈 수 있으므로 1초 기준 30 L/min 만 허용된다
        assertEquals(30.0, tank.getInflow(), 1e-9);
        assertEquals(PUMP, tank.getRequestedInflow(), 1e-9);
        assertEquals(1, tank.getOverflowGuardCount());
    }

    @Test
    @DisplayName("계산 간격이 30초로 커져도 용량을 넘지 않는다")
    void largeTimeStepDoesNotOverflow() {
        TankSimulator tank = new TankSimulator(1000.0, 999.0, PUMP, alwaysMax);

        tank.step(1000.0, 0.0, 30.0); // 30초 동안 켜져 있으면 30L 가 들어오려 한다

        assertEquals(1000.0, tank.getLevel(), 1e-9);
    }

    @Test
    @DisplayName("용량이 아주 작은 물탱크에서도 0 ~ 용량 범위를 지킨다")
    void smallTankStaysInRange() {
        TankSimulator tank = new TankSimulator(10.0, 5.0, PUMP, alwaysMax);

        for (int i = 0; i < 100; i++) {
            tank.step(5.0, 0.0, 1.0);
            assertTrue(tank.getLevel() >= 0.0 && tank.getLevel() <= 10.0, "범위 벗어남: " + tank.getLevel());
        }
    }

    @Test
    @DisplayName("제어기가 최대보다 큰 값을 요청해도 펌프 최대 유량으로 제한된다")
    void requestIsLimitedToPumpMax() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, (level, target, dt) -> 1000.0);

        tank.step(700.0, 0.0, 1.0);

        assertEquals(PUMP, tank.getInflow(), 1e-9);
        assertEquals(501.0, tank.getLevel(), 1e-9);
    }

    @Test
    @DisplayName("시간 간격이 0 이하이면 예외가 발생한다")
    void zeroTimeStepThrows() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysMax);

        assertThrows(IllegalArgumentException.class, () -> tank.step(700.0, 0.0, 0.0));
    }

    // ---------- 성능 지표 (5-5) ----------

    @Test
    @DisplayName("평균 절대 오차는 목표와 수위의 차이를 시간으로 평균 낸 값이다")
    void meanAbsoluteError() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysZero);

        for (int i = 0; i < 10; i++) {
            tank.step(700.0, 0.0, 1.0); // 수위는 500 그대로 -> 오차는 계속 200
        }

        assertEquals(200.0, tank.getMetrics().meanAbsError(), 1e-9);
    }

    @Test
    @DisplayName("총 유입량은 실제로 들어간 물의 합이다 (60 L/min = 1초에 1L)")
    void totalInflow() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysMax);

        for (int i = 0; i < 5; i++) {
            tank.step(700.0, 0.0, 1.0);
        }

        assertEquals(5.0, tank.getMetrics().totalInflowLiters(), 1e-9);
    }

    @Test
    @DisplayName("펌프 가동 횟수는 꺼져 있다가 켜진 횟수이다")
    void pumpStarts() {
        double[] pattern = {60, 0, 60, 60, 0, 60};   // 켬, 끔, 켬, (계속 켬), 끔, 켬
        int[] index = {0};
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, (level, target, dt) -> pattern[index[0]++]);

        for (int i = 0; i < pattern.length; i++) {
            tank.step(700.0, 0.0, 1.0);
        }

        assertEquals(3, tank.getMetrics().pumpStarts());
    }

    @Test
    @DisplayName("목표 수위에 처음 닿은 시간을 기록한다 (목표 ± 용량의 0.1% = 1L 안)")
    void reachTime() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysMax);

        for (int i = 0; i < 205; i++) {
            tank.step(700.0, 0.0, 1.0); // 수위가 1초에 1L 오른다 -> 199초에 699L (목표와 1L 차이)
        }

        assertEquals(199.0, tank.getMetrics().reachSeconds(), 1e-9);
    }

    @Test
    @DisplayName("한 번의 계산 사이에 목표를 지나쳐도 도달한 것으로 본다")
    void reachByCrossingTheTarget() {
        TankSimulator tank = new TankSimulator(1000.0, 690.0, PUMP, alwaysMax);

        tank.step(700.0, 0.0, 30.0); // 30초 동안 30L 가 들어와 720L 가 된다 (목표를 지나침)

        assertEquals(30.0, tank.getMetrics().reachSeconds(), 1e-9);
    }

    @Test
    @DisplayName("위에서 내려와도 도달 시간을 기록한다")
    void reachFromAbove() {
        TankSimulator tank = new TankSimulator(1000.0, 800.0, PUMP, alwaysZero);

        for (int i = 0; i < 120; i++) {
            tank.step(700.0, 60.0, 1.0); // 유출 60 L/min -> 1초에 1L 내려간다 -> 99초에 701L
        }

        assertEquals(99.0, tank.getMetrics().reachSeconds(), 1e-9);
    }

    @Test
    @DisplayName("도달 전에는 도달 시간이 -1, 최대 편차는 0이다")
    void notReachedYet() {
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, alwaysZero);

        for (int i = 0; i < 10; i++) {
            tank.step(700.0, 0.0, 1.0);
        }

        assertEquals(-1.0, tank.getMetrics().reachSeconds(), 1e-9);
        assertEquals(0.0, tank.getMetrics().maxDeviation(), 1e-9);
    }

    @Test
    @DisplayName("최대 편차는 목표에 처음 닿은 '이후'의 편차만 센다")
    void maxDeviationCountsOnlyAfterReaching() {
        int[] index = {0};
        // 처음 199번은 펌프를 최대로, 그 뒤로는 펌프를 끈다
        TankSimulator tank = new TankSimulator(1000.0, 500.0, PUMP, (level, target, dt) -> index[0]++ < 199 ? 60.0 : 0.0);

        for (int i = 0; i < 199; i++) {
            tank.step(700.0, 0.0, 1.0);  // 699L 에 도달 (편차 1)
        }
        for (int i = 0; i < 30; i++) {
            tank.step(700.0, 5.0, 1.0);  // 펌프 OFF, 유출 5 L/min -> 30초 동안 2.5L 내려감 (편차 3.5)
        }

        assertEquals(199.0, tank.getMetrics().reachSeconds(), 1e-9);
        assertEquals(3.5, tank.getMetrics().maxDeviation(), 1e-9); // 처음 200L 오차는 포함되지 않는다
    }
}