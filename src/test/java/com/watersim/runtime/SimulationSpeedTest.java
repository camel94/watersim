package com.watersim.runtime;

import com.watersim.simulation.OutletSpec;
import com.watersim.simulation.SimulationEngine;
import com.watersim.simulation.SimulationSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 시연 배속이 "흐르는 시간"만 빠르게 하고 계산 결과는 바꾸지 않는지 확인하는 테스트
class SimulationSpeedTest {

    private static final List<OutletSpec> OUTLETS = List.of(
            new OutletSpec(1, "샤워", 10),
            new OutletSpec(2, "세차", 15));

    private final AtomicLong clock = new AtomicLong(0);

    private SimulationEngine newEngine() {
        SimulationEngine engine = new SimulationEngine(1000, 650, 700, OUTLETS);
        engine.setOutletOn(1, true);
        engine.setOutletOn(2, true);
        return engine;
    }

    private void advance(RunningSimulation simulation, double realSeconds) {
        clock.addAndGet((long) (realSeconds * 1_000_000_000L));
        simulation.tickTo(clock.get());
    }

    @Test
    @DisplayName("배속을 정하지 않으면 1배속이다")
    void defaultSpeedIsOne() {
        RunningSimulation simulation = new RunningSimulation(1, 10, newEngine(), clock.get());
        assertEquals(1, simulation.getSpeed());

        advance(simulation, 3);
        assertEquals(3.0, simulation.getEngine().snapshot().elapsedSeconds(), 1e-9);
    }

    @Test
    @DisplayName("10배속이면 실제 3초에 시뮬레이션 30초가 흐른다")
    void tenTimesSpeedAdvancesTenTimesFaster() {
        RunningSimulation simulation = new RunningSimulation(1, 10, newEngine(), clock.get(), 10);

        advance(simulation, 3);

        assertEquals(30.0, simulation.getEngine().snapshot().elapsedSeconds(), 1e-9);
    }

    @Test
    @DisplayName("배속으로 달려도 수위와 지표는 1배속과 똑같다")
    void sameResultAsNormalSpeed() {
        RunningSimulation normal = new RunningSimulation(1, 10, newEngine(), clock.get(), 1);
        for (int i = 0; i < 60; i++) {
            advance(normal, 1);
        }

        clock.set(0);
        RunningSimulation fast = new RunningSimulation(1, 10, newEngine(), clock.get(), 10);
        for (int i = 0; i < 6; i++) {
            advance(fast, 1);
        }

        SimulationSnapshot a = normal.getEngine().snapshot();
        SimulationSnapshot b = fast.getEngine().snapshot();
        assertEquals(a.elapsedSeconds(), b.elapsedSeconds(), 1e-9);
        assertEquals(a.onOff().level(), b.onOff().level(), 1e-9);
        assertEquals(a.pid().level(), b.pid().level(), 1e-9);
        assertEquals(a.onOffMetrics().meanAbsError(), b.onOffMetrics().meanAbsError(), 1e-9);
        assertEquals(a.pidMetrics().meanAbsError(), b.pidMetrics().meanAbsError(), 1e-9);
    }

    @Test
    @DisplayName("배속이어도 기록은 시뮬레이션 시간 5초 간격으로 남는다")
    void samplesEveryFiveSimulatedSeconds() {
        RunningSimulation simulation = new RunningSimulation(1, 10, newEngine(), clock.get(), 10);

        advance(simulation, 3); // 시뮬레이션 30초

        List<SimulationRecorder.Point> points = simulation.getRecorder().points();
        assertEquals(7, points.size()); // 0, 5, 10, 15, 20, 25, 30초
        for (int i = 0; i < points.size(); i++) {
            assertEquals(i * 5.0, points.get(i).elapsedSeconds(), 1e-9);
        }
    }

    @Test
    @DisplayName("1배속보다 작은 값은 거부한다")
    void speedBelowOneIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new RunningSimulation(1, 10, newEngine(), 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new RunningSimulation(1, 10, newEngine(), 0, -5));
    }

    @Test
    @DisplayName("매니저에서 배속을 지정해 시작하면 그 배속으로 실행된다")
    void managerStartsWithSpeed() {
        SimulationManager manager = new SimulationManager(clock::get);

        RunningSimulation simulation = manager.start(1, 10, newEngine(), 5);
        assertEquals(5, simulation.getSpeed());

        clock.addAndGet(2_000_000_000L);
        manager.tickAll();
        assertEquals(10.0, simulation.getEngine().snapshot().elapsedSeconds(), 1e-9);
        assertTrue(manager.isRunning(1));
    }
}
