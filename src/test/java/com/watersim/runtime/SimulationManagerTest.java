package com.watersim.runtime;

import com.watersim.simulation.OutletSpec;
import com.watersim.simulation.SimulationEngine;
import com.watersim.simulation.SimulationSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// SimulationManager 확인 테스트 (스프링도, DB도, 진짜 1초 기다림도 필요 없다)
// "가짜 시계"(clock)를 넣어서, 시간을 우리가 원하는 만큼 한 번에 흘려 보낸다
class SimulationManagerTest {

    private static final List<OutletSpec> OUTLETS = List.of(
            new OutletSpec(1, "샤워", 10),
            new OutletSpec(2, "설거지", 6),
            new OutletSpec(3, "세차", 15),
            new OutletSpec(4, "세탁기", 8));

    // 가짜 시계: 값(나노초)을 우리가 직접 올려서 시간을 흘려 보낸다
    // AtomicLong : 여러 스레드가 동시에 바꿔도 안전한 long 값
    private final AtomicLong clock = new AtomicLong(0);
    private final SimulationManager manager = new SimulationManager(clock::get);

    private void advanceSeconds(double seconds) {
        clock.addAndGet((long) (seconds * 1_000_000_000L));
    }

    private SimulationEngine newEngine() {
        return new SimulationEngine(1000, 500, 700, OUTLETS);
    }

    @Test
    @DisplayName("시작하면 실행 목록에 등록되고, 같은 물탱크로 다시 시작하면 예외가 발생한다")
    void startRegistersAndBlocksDuplicate() {
        RunningSimulation first = manager.start(1, 10, newEngine());

        assertTrue(manager.isRunning(1));
        assertEquals(1, manager.runningCount());
        assertThrows(IllegalStateException.class, () -> manager.start(1, 10, newEngine()));
        assertEquals(1, manager.runningCount());
        // 중복 시작이 실패해도 목록에는 처음 시작한 시뮬레이션이 그대로 남아 있어야 한다
        assertTrue(manager.find(1).get() == first, "기존 시뮬레이션이 다른 것으로 바뀜");
    }

    @Test
    @DisplayName("서로 다른 물탱크의 시뮬레이션은 독립적으로 계산된다")
    void differentTanksRunIndependently() {
        SimulationEngine engineA = newEngine();
        SimulationEngine engineB = newEngine();
        manager.start(1, 10, engineA);
        manager.start(2, 20, engineB);
        engineA.setOutletOn(1, true); // A 물탱크에만 샤워(10 L/min)를 켠다

        advanceSeconds(1);
        manager.tickAll();

        // 두 방식 모두 처음에는 펌프 최대(60)로 채우므로 1초 뒤 수위 = 500 + (60 - 유출) / 60
        assertEquals(500 + (60.0 - 10.0) / 60.0, engineA.snapshot().onOff().level(), 1e-9);
        assertEquals(500 + (60.0 - 0.0) / 60.0, engineB.snapshot().onOff().level(), 1e-9);
    }

    @Test
    @DisplayName("계산에는 '호출 횟수'가 아니라 실제로 흐른 시간이 쓰인다")
    void usesRealElapsedTime() {
        SimulationEngine engine = newEngine();
        manager.start(1, 10, engine);

        advanceSeconds(1);
        manager.tickAll();
        assertEquals(1.0, engine.snapshot().elapsedSeconds(), 1e-6);

        advanceSeconds(2.5); // 호출 간격이 불규칙해도
        manager.tickAll();
        assertEquals(3.5, engine.snapshot().elapsedSeconds(), 1e-6); // 흐른 시간만큼 누적된다
    }

    @Test
    @DisplayName("계산이 30초 늦어져도 1초씩 30번 계산한 것과 같은 결과가 된다")
    void delayedTickIsCaughtUp() {
        SimulationEngine delayed = newEngine();
        SimulationEngine reference = newEngine();
        manager.start(1, 10, delayed);

        advanceSeconds(30);   // 스케줄러가 30초 동안 호출되지 못했다고 가정
        manager.tickAll();    // 한 번에 30초를 따라잡는다

        for (int i = 0; i < 30; i++) {
            reference.tick(1); // 기준: 1초씩 30번
        }
        assertEquals(reference.snapshot().onOff().level(), delayed.snapshot().onOff().level(), 1e-9);
        assertEquals(reference.snapshot().pid().level(), delayed.snapshot().pid().level(), 1e-9);
        assertEquals(30.0, delayed.snapshot().elapsedSeconds(), 1e-6);
    }

    @Test
    @DisplayName("종료하면 마지막 시간까지 계산하고, 수도를 모두 끄고, 목록에서 빠진다")
    void stopCatchesUpAndTurnsOutletsOff() {
        SimulationEngine engine = newEngine();
        manager.start(1, 10, engine);
        engine.setOutletOn(1, true);

        advanceSeconds(5);                         // 5초가 흘렀지만 스케줄러는 아직 계산하지 않았다
        RunningSimulation stopped = manager.stop(1);

        SimulationSnapshot snapshot = stopped.getEngine().snapshot();
        assertEquals(5.0, snapshot.elapsedSeconds(), 1e-6); // 종료 시점에 마지막 5초를 반영했다
        assertEquals(0.0, snapshot.outflowLpm(), 1e-9);     // 수도는 모두 OFF
        assertTrue(stopped.isStopped());
        assertFalse(manager.isRunning(1));
        assertEquals(0, manager.runningCount());
    }

    @Test
    @DisplayName("실행 중이 아닌 물탱크를 종료하면 예외가 발생하고, 종료 뒤에는 다시 시작할 수 있다")
    void stopWithoutRunningThrowsAndRestartIsAllowed() {
        assertThrows(IllegalStateException.class, () -> manager.stop(1));

        manager.start(1, 10, newEngine());
        manager.stop(1);
        assertThrows(IllegalStateException.class, () -> manager.stop(1)); // 두 번 종료할 수 없다

        manager.start(1, 10, newEngine()); // 종료한 뒤에는 새로 시작할 수 있다
        assertTrue(manager.isRunning(1));
    }

    @Test
    @DisplayName("종료된 시뮬레이션은 시간이 더 흘러도 계산되지 않는다")
    void stoppedSimulationIgnoresLaterTicks() {
        RunningSimulation simulation = manager.start(1, 10, newEngine());
        manager.stop(1);
        double elapsedAtStop = simulation.getEngine().snapshot().elapsedSeconds();

        advanceSeconds(10);
        simulation.tickTo(clock.get()); // 종료된 객체를 직접 계산시켜 봐도

        assertEquals(elapsedAtStop, simulation.getEngine().snapshot().elapsedSeconds(), 1e-9); // 변화 없음
    }

    @Test
    @DisplayName("한 시뮬레이션에서 오류가 나도 다른 시뮬레이션은 계속 계산된다")
    void oneFailureDoesNotStopOthers() {
        // 계산할 때마다 일부러 오류를 던지는 엔진 (익명 클래스로 tick 을 덮어쓴다)
        SimulationEngine broken = new SimulationEngine(1000, 500, 700, OUTLETS) {
            @Override
            public synchronized void tick(double seconds) {
                throw new IllegalStateException("일부러 낸 오류");
            }
        };
        SimulationEngine healthy = newEngine();
        manager.start(1, 10, broken);
        manager.start(2, 20, healthy);

        advanceSeconds(1);
        manager.tickAll(); // 오류가 밖으로 새어 나오면 이 줄에서 테스트가 실패한다

        assertEquals(1.0, healthy.snapshot().elapsedSeconds(), 1e-6);
    }

    @Test
    @DisplayName("수도 변경은 '변경 시점'까지 먼저 계산한 뒤에 적용된다")
    void modifyAppliesAfterCatchingUpToNow() {
        SimulationEngine engine = newEngine();
        manager.start(1, 10, engine);

        advanceSeconds(10);                                  // 10초 동안 수도는 하나도 켜지 않았다
        manager.modify(1, e -> e.setOutletOn(1, true));      // 그리고 '지금' 샤워를 켠다

        // 지난 10초는 유출 0 으로 계산되어야 한다: 500 + 60 / 60 x 10 = 510
        // (바꾸는 조건이 지난 10초에도 적용되었다면 509.17 이 되었을 것이다)
        assertEquals(510.0, engine.snapshot().onOff().level(), 1e-9);
        assertEquals(10.0, engine.snapshot().outflowLpm(), 1e-9); // 켠 이후부터는 샤워(10 L/min)가 적용된다
    }

    @Test
    @DisplayName("실행 중이 아닌 물탱크를 변경하려 하면 예외가 발생한다")
    void modifyWithoutRunningThrows() {
        assertThrows(IllegalStateException.class, () -> manager.modify(1, e -> e.setOutletOn(1, true)));
    }

    @Test
    @DisplayName("[스모크] 계산·수도 토글·조회가 동시에 일어나도 오류 없이 수위가 범위를 지킨다")
    void concurrencySmokeTest() throws InterruptedException {
        SimulationEngine engine = newEngine();
        manager.start(1, 10, engine);
        AtomicReference<Throwable> error = new AtomicReference<>(); // 다른 스레드의 오류를 담아 두는 상자

        // 스레드 1: 스케줄러 역할 (시간을 조금씩 흘리며 계산)
        Thread ticker = new Thread(() -> run(error, () -> {
            for (int i = 0; i < 5000; i++) {
                advanceSeconds(0.01);
                manager.tickAll();
            }
        }));
        // 스레드 2: 사용자 역할 (수도를 계속 켜고 끈다)
        Thread toggler = new Thread(() -> run(error, () -> {
            for (int i = 0; i < 5000; i++) {
                engine.setOutletOn(1 + (i % 4), i % 2 == 0);
            }
        }));
        // 스레드 3: 화면 역할 (상태를 계속 조회한다)
        Thread reader = new Thread(() -> run(error, () -> {
            for (int i = 0; i < 5000; i++) {
                SimulationSnapshot s = engine.snapshot();
                if (s.onOff().level() < 0 || s.onOff().level() > 1000 || s.pid().level() < 0 || s.pid().level() > 1000) {
                    throw new IllegalStateException("수위가 범위를 벗어남");
                }
            }
        }));

        ticker.start();
        toggler.start();
        reader.start();
        ticker.join();
        toggler.join();
        reader.join();

        assertTrue(error.get() == null, "동시 실행 중 오류: " + error.get());
    }

    // 스레드 안에서 발생한 오류를 error 상자에 담아 두는 도우미 메서드
    private static void run(AtomicReference<Throwable> error, Runnable body) {
        try {
            body.run();
        } catch (Throwable t) {
            error.compareAndSet(null, t);
        }
    }
}