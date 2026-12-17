package com.watersim.runtime;

import com.watersim.simulation.OutletState;
import com.watersim.simulation.SimulationEngine;
import com.watersim.simulation.SimulationSnapshot;

import java.time.LocalDateTime;
import java.util.function.Consumer;

// "지금 실행 중인 시뮬레이션 1개"에 대한 정보를 묶어 둔 클래스
//   - 어느 물탱크, 누구 것인지
//   - 계산을 담당하는 엔진 (5-1에서 만든 SimulationEngine)
//   - 시작 시각 (나중에 DB에 저장할 때 사용)
//   - 마지막으로 계산한 시각 (실제로 얼마나 시간이 흘렀는지 구하는 데 사용)
public class RunningSimulation {

    private final long tankId;
    private final long memberId;
    private final SimulationEngine engine;
    private final LocalDateTime startedAt;

    private final SimulationRecorder recorder = new SimulationRecorder(); // 실행 중의 기록 (종료할 때 DB 에 저장한다)
    private Long simulationId;       // DB 의 simulation 테이블 번호 (시작 기록을 저장한 뒤에 채워진다)

    private final int speed;          // 시연 배속 (1 = 실제 시간과 같음)
    private long lastTickNanos;       // 마지막으로 계산한 시각 (System.nanoTime 기준, 나노초)
    private boolean stopped = false;  // 종료되었는지
    private LocalDateTime endedAt;    // 종료 시각 (종료 전에는 null)

    // 배속을 지정하지 않으면 1배속(실제 시간)이다
    public RunningSimulation(long tankId, long memberId, SimulationEngine engine, long nowNanos) {
        this(tankId, memberId, engine, nowNanos, 1);
    }

    public RunningSimulation(long tankId, long memberId, SimulationEngine engine, long nowNanos, int speed) {
        if (speed < 1) {
            throw new IllegalArgumentException("error.sim.speed");
        }
        this.speed = speed;
        this.tankId = tankId;
        this.memberId = memberId;
        this.engine = engine;
        this.startedAt = LocalDateTime.now();
        this.lastTickNanos = nowNanos;
        recorder.sampleIfDue(engine.snapshot()); // 시작 직후(0초)의 상태를 첫 기록으로 남긴다
    }

    // 지금(nowNanos)까지 실제로 흐른 시간만큼 계산을 진행한다
    // 스케줄러가 1초마다 호출하지만, 호출이 늦어져도 "마지막 계산 이후 실제로 흐른 시간"을 구해서 넣으므로
    // 시뮬레이션 시간이 실제 시간과 어긋나지 않는다
    // synchronized : 스케줄러와 종료 요청이 동시에 이 객체를 건드려도 순서대로 처리되게 한다
    public synchronized void tickTo(long nowNanos) {
        if (stopped) {
            return; // 이미 종료된 시뮬레이션은 더 계산하지 않는다
        }
        double elapsedSeconds = (nowNanos - lastTickNanos) / 1_000_000_000.0; // 나노초 -> 초
        lastTickNanos = nowNanos;
        if (elapsedSeconds > 0) {
            // 배속이 있으면 실제로 흐른 시간에 배속을 곱한 만큼 시뮬레이션 시간이 흐른다
            double simSeconds = elapsedSeconds * speed;
            if (speed == 1) {
                engine.tick(simSeconds);
                recorder.sampleIfDue(engine.snapshot()); // 기록할 때가 되었으면 한 줄 기록한다
            } else {
                // 배속일 때는 1초(시뮬레이션 시간)씩 나눠서 계산하고 그때마다 기록 시점을 확인한다
                // 한 번에 계산하면 5초 간격 기록이 10초, 30초 간격으로 성기게 남기 때문이다
                double remaining = simSeconds;
                while (remaining > 1e-9) {
                    double step = Math.min(remaining, 1.0);
                    engine.tick(step);
                    recorder.sampleIfDue(engine.snapshot());
                    remaining -= step;
                }
            }
        }
    }

    // 사용자의 조작(수도 ON/OFF, 목표 수위 변경)을 "지금 이 순간"에 적용한다
    //   1) 먼저 지금까지 흐른 시간을 이전 조건으로 계산하고
    //   2) 그 다음에 변경을 적용한다
    // 이렇게 하지 않으면, 마지막 계산 이후 최대 1초 동안의 시간에도 새 조건이 소급 적용되어 버린다
    // (예: 0.9초 전부터 샤워가 켜져 있었던 것처럼 계산됨)
    // change : 엔진에 적용할 변경 (람다식으로 받는다. 예: engine -> engine.setOutletOn(1, true))
    public synchronized void applyAtNow(long nowNanos, Consumer<SimulationEngine> change) {
        if (stopped) {
            throw new IllegalStateException("error.sim.alreadyFinished");
        }
        tickTo(nowNanos);
        change.accept(engine);
    }

    // 종료 처리: 마지막으로 현재 시각까지 계산하고, 모든 수도를 끄고, 더 이상 계산하지 않도록 표시한다
    public synchronized void finish(long nowNanos) {
        if (stopped) {
            return;
        }
        tickTo(nowNanos);              // 마지막 계산 이후 흐른 시간까지 반영한다

        // 종료하면서 꺼지는 수도도 "OFF" 로 기록해 둔다 (기록만 보고도 수도 상태를 처음부터 끝까지 따라갈 수 있게)
        SimulationSnapshot before = engine.snapshot();
        for (OutletState outlet : before.outlets()) {
            if (outlet.on()) {
                recorder.addOutletEvent(before.elapsedSeconds(), outlet.outletId(), outlet.name(), false);
            }
        }

        engine.turnAllOutletsOff();    // 종료하면 수도를 모두 OFF 로 만든다 (메모 6.3)
        recorder.sampleFinal(engine.snapshot()); // 종료 시점의 마지막 상태를 기록한다
        stopped = true;
        endedAt = LocalDateTime.now();
    }

    public int getSpeed() {
        return speed;
    }

    public long getTankId() {
        return tankId;
    }

    public long getMemberId() {
        return memberId;
    }

    public SimulationEngine getEngine() {
        return engine;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public SimulationRecorder getRecorder() {
        return recorder;
    }

    public synchronized Long getSimulationId() {
        return simulationId;
    }

    public synchronized void setSimulationId(Long simulationId) {
        this.simulationId = simulationId;
    }

    public synchronized LocalDateTime getEndedAt() {
        return endedAt;
    }

    public synchronized boolean isStopped() {
        return stopped;
    }
}
