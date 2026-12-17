package com.watersim.simulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 시뮬레이션 엔진(ON/OFF 탱크 + PID 탱크 + 수도 + 목표 수위)을 통째로 확인하는 테스트
class SimulationEngineTest {

    // 기본 수도 4개: 샤워 10, 설거지 6, 세차 15, 세탁기 8 (L/min)
    private static final List<OutletSpec> OUTLETS = List.of(
            new OutletSpec(1, "샤워", 10),
            new OutletSpec(2, "설거지", 6),
            new OutletSpec(3, "세차", 15),
            new OutletSpec(4, "세탁기", 8)
    );

    private SimulationEngine newEngine(double capacity, double initial, double target) {
        return new SimulationEngine(capacity, initial, target, OUTLETS);
    }

    @Test
    @DisplayName("켜진 수도의 유출량을 합산한다")
    void sumsOutflowOfOpenOutlets() {
        SimulationEngine engine = newEngine(1000, 500, 700);

        assertEquals(0.0, engine.snapshot().outflowLpm(), 1e-9); // 처음에는 모두 꺼져 있다

        engine.setOutletOn(1, true);  // 샤워 10
        engine.setOutletOn(2, true);  // 설거지 6
        assertEquals(16.0, engine.snapshot().outflowLpm(), 1e-9);

        engine.setOutletOn(3, true);  // 세차 15
        engine.setOutletOn(4, true);  // 세탁기 8
        assertEquals(39.0, engine.snapshot().outflowLpm(), 1e-9);

        engine.setOutletOn(1, false);
        assertEquals(29.0, engine.snapshot().outflowLpm(), 1e-9);
    }

    @Test
    @DisplayName("같은 초기 조건과 같은 유출을 ON/OFF와 PID에 똑같이 적용한다")
    void bothMethodsStartFromSameCondition() {
        SimulationEngine engine = newEngine(1000, 500, 700);
        engine.setOutletOn(1, true);

        SimulationSnapshot start = engine.snapshot();
        assertEquals(500.0, start.onOff().level(), 1e-9);
        assertEquals(500.0, start.pid().level(), 1e-9);

        // 처음 10초는 두 방식 모두 오차가 커서 펌프를 최대로 켠다 -> 수위가 같다
        engine.tick(10);
        SimulationSnapshot after = engine.snapshot();
        assertEquals(after.onOff().level(), after.pid().level(), 1e-9);
        assertEquals(500.0 + (60.0 - 10.0) * 10 / 60.0, after.onOff().level(), 1e-6);
    }

    @Test
    @DisplayName("목표 수위를 바꾸면 두 방식 모두에 반영된다")
    void targetChangeAppliesToBoth() {
        SimulationEngine engine = newEngine(1000, 500, 700);

        engine.setTargetLevel(800);

        SimulationSnapshot snapshot = engine.snapshot();
        assertEquals(800.0, snapshot.targetLevel(), 1e-9);
        assertEquals(300.0, snapshot.onOff().error(), 1e-9); // 800 - 500
        assertEquals(300.0, snapshot.pid().error(), 1e-9);
        assertEquals(790.0, snapshot.onOffLowerLimit(), 1e-9); // 800 - 1%
        assertEquals(810.0, snapshot.onOffUpperLimit(), 1e-9);
    }

    @Test
    @DisplayName("목표 수위가 용량을 넘거나 없는 수도 번호이면 예외가 발생한다")
    void invalidInputThrows() {
        SimulationEngine engine = newEngine(1000, 500, 700);

        assertThrows(IllegalArgumentException.class, () -> engine.setTargetLevel(1001));
        assertThrows(IllegalArgumentException.class, () -> engine.setTargetLevel(-1));
        assertThrows(IllegalArgumentException.class, () -> engine.setOutletOn(99, true));
        assertThrows(IllegalArgumentException.class, () -> newEngine(1000, 1500, 700));
    }

    @Test
    @DisplayName("큰 시간이 한꺼번에 들어오면 1초씩 나눠서 계산한다")
    void largeTickIsSplitIntoSteps() {
        SimulationEngine once = newEngine(1000, 500, 700);
        SimulationEngine stepwise = newEngine(1000, 500, 700);
        once.setOutletOn(1, true);
        stepwise.setOutletOn(1, true);

        once.tick(300);                              // 한 번에 300초
        for (int i = 0; i < 300; i++) {
            stepwise.tick(1);                        // 1초씩 300번
        }

        assertEquals(stepwise.snapshot().onOff().level(), once.snapshot().onOff().level(), 1e-9);
        assertEquals(stepwise.snapshot().pid().level(), once.snapshot().pid().level(), 1e-9);
        assertEquals(300.0, once.snapshot().elapsedSeconds(), 1e-9);
    }

    @Test
    @DisplayName("종료하면 모든 수도가 꺼진다")
    void turnAllOutletsOff() {
        SimulationEngine engine = newEngine(1000, 500, 700);
        engine.setOutletOn(1, true);
        engine.setOutletOn(3, true);

        engine.turnAllOutletsOff();

        assertEquals(0.0, engine.snapshot().outflowLpm(), 1e-9);
        for (OutletState state : engine.snapshot().outlets()) {
            assertFalse(state.on());
        }
    }

    @Test
    @DisplayName("목표 수위가 용량과 같아도 두 방식 모두 용량을 넘지 않는다")
    void neverOverflowsWhenTargetIsCapacity() {
        SimulationEngine engine = newEngine(1000, 995, 1000);

        for (int second = 0; second < 600; second++) {
            engine.tick(1);
            SimulationSnapshot s = engine.snapshot();
            assertTrue(s.onOff().level() <= 1000.0, "ON/OFF 용량 초과: " + s.onOff().level());
            assertTrue(s.pid().level() <= 1000.0, "PID 용량 초과: " + s.pid().level());
        }
    }

    @Test
    @DisplayName("스케줄러 호출 간격이 조금씩 들쭉날쭉해도 PID 유입량이 0과 최대 사이를 오락가락하지 않는다")
    void irregularTickIntervalsDoNotMakePidFlap() {
        SimulationEngine engine = newEngine(1000, 650, 700);
        engine.setOutletOn(1, true);
        engine.setOutletOn(2, true); // 유출 16 L/min

        Random random = new Random(42); // 시드를 고정해서 매번 같은 간격이 나오게 한다
        double previousInflow = -1;
        double biggestJump = 0;

        for (int i = 0; i < 400; i++) {
            engine.tick(0.98 + 0.04 * random.nextDouble()); // 0.98 ~ 1.02초 사이의 불규칙한 간격 (실제 스케줄러처럼)
            SimulationSnapshot s = engine.snapshot();
            double inflow = s.pid().inflow();

            // 처음 70초는 펌프 최대(60)에서 빠져나오는 구간이라 제외하고, 그 이후 연속된 두 값의 변화를 본다
            if (s.elapsedSeconds() > 70 && previousInflow >= 0) {
                biggestJump = Math.max(biggestJump, Math.abs(inflow - previousInflow));
            }
            previousInflow = inflow;
        }

        // 정상이면 변화가 5 L/min 안팎이다. 속도 계산이 잘못되면 0 <-> 60 으로 튀어서 50 이상이 된다
        assertTrue(biggestJump < 10.0, "유입량이 갑자기 튐: 최대 변화 " + biggestJump);
    }

    @Test
    @DisplayName("수도를 모두 켜도(39 L/min) 두 방식 모두 목표 근처를 유지한다")
    void holdsTargetWithAllOutletsOn() {
        SimulationEngine engine = newEngine(1000, 700, 700);
        for (int id = 1; id <= 4; id++) {
            engine.setOutletOn(id, true);
        }

        // 처음 10분은 안정화, 이후 20분 동안 수위가 목표 근처인지 확인
        engine.tick(600);
        double onOffMin = Double.MAX_VALUE, onOffMax = 0, pidMin = Double.MAX_VALUE, pidMax = 0;
        for (int second = 0; second < 1200; second++) {
            engine.tick(1);
            SimulationSnapshot s = engine.snapshot();
            onOffMin = Math.min(onOffMin, s.onOff().level());
            onOffMax = Math.max(onOffMax, s.onOff().level());
            pidMin = Math.min(pidMin, s.pid().level());
            pidMax = Math.max(pidMax, s.pid().level());
        }

        // ON/OFF 는 상·하한(690~710L) 부근을 오르내린다
        assertTrue(onOffMin > 685.0 && onOffMax < 715.0, "ON/OFF 범위: " + onOffMin + " ~ " + onOffMax);
        // PID 는 목표에 거의 붙어 있다
        assertTrue(pidMin > 698.0 && pidMax < 702.0, "PID 범위: " + pidMin + " ~ " + pidMax);
    }

    @Test
    @DisplayName("같은 조건에서 PID 는 ON/OFF 보다 평균 오차와 펌프 가동 횟수가 작다")
    void pidBeatsOnOffInMetrics() {
        SimulationEngine engine = newEngine(1000, 650, 700);
        engine.setOutletOn(1, true);
        engine.setOutletOn(2, true); // 유출 16 L/min

        engine.tick(1800);           // 30분

        SimulationSnapshot s = engine.snapshot();
        ControlMetrics onOff = s.onOffMetrics();
        ControlMetrics pid = s.pidMetrics();

        assertTrue(pid.meanAbsError() < onOff.meanAbsError(),
                "MAE PID " + pid.meanAbsError() + " vs ON/OFF " + onOff.meanAbsError());
        assertTrue(pid.pumpStarts() < onOff.pumpStarts(),
                "가동 횟수 PID " + pid.pumpStarts() + " vs ON/OFF " + onOff.pumpStarts());
        assertTrue(onOff.pumpStarts() >= 5, "ON/OFF 는 30분 동안 여러 번 켜져야 한다: " + onOff.pumpStarts());
        assertTrue(pid.maxDeviation() < onOff.maxDeviation(),
                "최대 편차 PID " + pid.maxDeviation() + " vs ON/OFF " + onOff.maxDeviation());
        // 두 방식 모두 목표 수위에 닿았다. ON/OFF 는 펌프를 최대로 켜 두어서 더 빨리 닿는다 (PID 는 속도를 줄이며 천천히 닿는다)
        assertTrue(onOff.reachSeconds() > 0 && pid.reachSeconds() > 0);
        assertTrue(onOff.reachSeconds() < pid.reachSeconds(),
                "도달 시간 ON/OFF " + onOff.reachSeconds() + " vs PID " + pid.reachSeconds());
    }
}