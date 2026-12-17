package com.watersim.runtime;

import com.watersim.simulation.OutletSpec;
import com.watersim.simulation.SimulationEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 시뮬레이션 기록(SimulationRecorder)이 언제, 무엇을 기록하는지 확인하는 테스트
// 가짜 시계로 시간을 마음대로 흘려 보낸다
class SimulationRecorderTest {

    private static final List<OutletSpec> OUTLETS = List.of(
            new OutletSpec(1, "샤워", 10),
            new OutletSpec(2, "설거지", 6),
            new OutletSpec(3, "세차", 15));

    private final AtomicLong clock = new AtomicLong(0);

    private RunningSimulation newSimulation() {
        return new RunningSimulation(1, 10, new SimulationEngine(1000, 500, 700, OUTLETS), clock.get());
    }

    // 시계를 seconds 만큼 흘리고, 그 시각까지 계산시킨다
    private void advance(RunningSimulation simulation, double seconds) {
        clock.addAndGet((long) (seconds * 1_000_000_000L));
        simulation.tickTo(clock.get());
    }

    @Test
    @DisplayName("시작하자마자 0초 시점의 첫 기록이 남는다")
    void firstPointIsRecordedAtStart() {
        RunningSimulation simulation = newSimulation();

        List<SimulationRecorder.Point> points = simulation.getRecorder().points();
        assertEquals(1, points.size());
        assertEquals(0.0, points.get(0).elapsedSeconds(), 1e-9);
        assertEquals(500.0, points.get(0).onOffLevel(), 1e-9);
        assertEquals(700.0, points.get(0).targetLevel(), 1e-9);
    }

    @Test
    @DisplayName("5초 간격으로 기록한다")
    void recordsEveryFiveSeconds() {
        RunningSimulation simulation = newSimulation();

        for (int i = 0; i < 12; i++) {
            advance(simulation, 1); // 1초씩 12번 = 12초
        }

        List<SimulationRecorder.Point> points = simulation.getRecorder().points();
        assertEquals(3, points.size());                                  // 0초, 5초, 10초
        assertEquals(5.0, points.get(1).elapsedSeconds(), 1e-9);
        assertEquals(10.0, points.get(2).elapsedSeconds(), 1e-9);
    }

    @Test
    @DisplayName("계산이 30초 밀렸다가 한 번에 따라잡으면 한 줄만 기록하고 다음부터 정상 간격으로 이어진다")
    void longCatchUpIsRecordedOnce() {
        RunningSimulation simulation = newSimulation();

        advance(simulation, 30);
        assertEquals(2, simulation.getRecorder().points().size());      // 0초, 30초

        advance(simulation, 4);                                          // 34초: 아직 다음 기록 시각(35초) 전
        assertEquals(2, simulation.getRecorder().points().size());

        advance(simulation, 1);                                          // 35초
        assertEquals(3, simulation.getRecorder().points().size());
    }

    @Test
    @DisplayName("종료하면 마지막 상태를 기록하고, 켜져 있던 수도는 OFF 로 기록한다")
    void finishRecordsFinalPointAndOffEvents() {
        RunningSimulation simulation = newSimulation();
        simulation.getEngine().setOutletOn(1, true); // 샤워 ON
        simulation.getEngine().setOutletOn(3, true); // 세차 ON
        advance(simulation, 7.3);                    // 5초 기록 시각을 넘겼으므로 7.3초에 한 줄 기록된다

        clock.addAndGet(700_000_000L);               // 0.7초 더 흘러 8.0초
        simulation.finish(clock.get());

        List<SimulationRecorder.Point> points = simulation.getRecorder().points();
        assertEquals(3, points.size());                                  // 0초, 7.3초, 종료 시점 8.0초
        assertEquals(8.0, points.get(2).elapsedSeconds(), 1e-6);
        assertEquals(0.0, points.get(2).outflowLpm(), 1e-9);             // 종료 후이므로 수도는 모두 꺼진 상태

        List<SimulationRecorder.OutletEvent> events = simulation.getRecorder().outletEvents();
        assertEquals(2, events.size());                                  // 켜져 있던 2개만 OFF 로 기록된다
        assertEquals("샤워", events.get(0).outletName());
        assertEquals("세차", events.get(1).outletName());
        assertEquals(8.0, events.get(0).elapsedSeconds(), 1e-6);
        assertTrue(!events.get(0).on() && !events.get(1).on());
    }

    @Test
    @DisplayName("방금 기록한 시각에 종료하면 같은 시각을 중복해서 기록하지 않는다")
    void finishDoesNotDuplicateSamePoint() {
        RunningSimulation simulation = newSimulation();
        advance(simulation, 5);                       // 5초에 기록됨

        simulation.finish(clock.get());               // 같은 시각에 종료

        assertEquals(2, simulation.getRecorder().points().size()); // 0초, 5초
    }

    @Test
    @DisplayName("기록은 최대 개수를 넘지 않고, 종료 시의 마지막 기록만 추가로 남는다")
    void recordingIsCapped() {
        RunningSimulation simulation = newSimulation();

        for (int i = 0; i < SimulationRecorder.MAX_SAMPLES + 10; i++) {
            advance(simulation, 5);
        }
        assertEquals(SimulationRecorder.MAX_SAMPLES, simulation.getRecorder().points().size());

        simulation.finish(clock.get());
        assertEquals(SimulationRecorder.MAX_SAMPLES + 1, simulation.getRecorder().points().size());
    }

    @Test
    @DisplayName("기록 목록은 복사본이라 밖에서 바꿀 수 없다")
    void returnedListsAreReadOnly() {
        RunningSimulation simulation = newSimulation();

        assertThrows(UnsupportedOperationException.class, () -> simulation.getRecorder().points().clear());
        assertThrows(UnsupportedOperationException.class, () -> simulation.getRecorder().outletEvents().clear());
    }
}