package com.watersim.simulation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 시뮬레이션 1개를 통째로 관리하는 클래스
//   - ON/OFF 탱크 1개 + PID 탱크 1개 (수위는 따로, 나머지 조건은 공통)
//   - 수도 ON/OFF 상태 (두 방식에 똑같이 적용된다)
//   - 목표 수위 (두 방식에 똑같이 적용된다)
//   - 경과 시간
//
// synchronized : 한 번에 한 곳에서만 이 메서드를 실행하게 하는 잠금이다.
//   나중에 "1초마다 계산하는 스케줄러"와 "사용자의 수도 ON/OFF 요청"이 동시에 같은 시뮬레이션을 건드려도
//   값이 꼬이지 않게 하려고 미리 걸어 둔다
public class SimulationEngine {

    private final double capacity;
    private final List<OutletSpec> outlets;
    private final Map<Long, Boolean> outletOn = new LinkedHashMap<>(); // 수도 번호 -> 켜져 있는지

    private final OnOffControlStrategy onOffStrategy;
    private final TankSimulator onOffTank;
    private final TankSimulator pidTank;

    private double targetLevel;
    private double elapsedSeconds = 0.0;

    public SimulationEngine(double capacity, double initialLevel, double targetLevel, List<OutletSpec> outlets) {
        this(capacity, initialLevel, targetLevel, outlets, SimulationConstants.MAX_PUMP_FLOW_LPM);
    }

    public SimulationEngine(double capacity, double initialLevel, double targetLevel,
                            List<OutletSpec> outlets, double maxPumpFlow) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("용량은 0보다 커야 합니다.");
        }
        if (initialLevel < 0 || initialLevel > capacity) {
            throw new IllegalArgumentException("초기 수위는 0 이상 용량 이하여야 합니다.");
        }
        checkTarget(capacity, targetLevel);

        this.capacity = capacity;
        this.targetLevel = targetLevel;
        this.outlets = List.copyOf(outlets);
        for (OutletSpec outlet : this.outlets) {
            outletOn.put(outlet.outletId(), false); // 처음에는 모든 수도가 꺼져 있다
        }

        // 두 방식은 같은 초기 수위, 같은 펌프 최대 유량으로 시작한다 (공정한 비교)
        this.onOffStrategy = new OnOffControlStrategy(capacity, maxPumpFlow);
        this.onOffTank = new TankSimulator(capacity, initialLevel, maxPumpFlow, onOffStrategy);
        this.pidTank = new TankSimulator(capacity, initialLevel, maxPumpFlow,
                new PidControlStrategy(maxPumpFlow));
    }

    // 시간이 seconds(초) 만큼 흘렀다고 보고 계산한다
    // 계산이 늦어져서 큰 시간이 한꺼번에 들어와도, 1초씩 나눠서 여러 번 계산한다
    // (한 번에 큰 시간으로 계산하면 제어기가 중간에 반응하지 못하기 때문)
    public synchronized void tick(double seconds) {
        if (seconds < 0) {
            throw new IllegalArgumentException("시간은 음수일 수 없습니다.");
        }

        double remaining = seconds;
        while (remaining > 1e-9) {
            double dt = Math.min(remaining, SimulationConstants.STEP_SECONDS);
            double outflow = currentOutflow();

            // 같은 유출량, 같은 목표 수위를 두 방식에 똑같이 적용한다
            onOffTank.step(targetLevel, outflow, dt);
            pidTank.step(targetLevel, outflow, dt);

            elapsedSeconds += dt;
            remaining -= dt;
        }
    }

    // 수도 하나를 켜거나 끈다
    public synchronized void setOutletOn(long outletId, boolean on) {
        if (!outletOn.containsKey(outletId)) {
            throw new IllegalArgumentException("error.outlet.notFound");
        }
        outletOn.put(outletId, on);
    }

    // 목표 수위를 바꾼다 (0 ~ 용량)
    public synchronized void setTargetLevel(double newTarget) {
        checkTarget(capacity, newTarget);
        this.targetLevel = newTarget;
    }

    // 모든 수도를 끈다 (시뮬레이션 종료 때 사용)
    public synchronized void turnAllOutletsOff() {
        outletOn.replaceAll((id, on) -> false);
    }

    // 현재 상태를 사진처럼 찍어서 돌려준다
    public synchronized SimulationSnapshot snapshot() {
        List<OutletState> states = new ArrayList<>();
        for (OutletSpec spec : outlets) {
            states.add(new OutletState(spec.outletId(), spec.name(), spec.flowRate(), outletOn.get(spec.outletId())));
        }

        return new SimulationSnapshot(
                elapsedSeconds,
                capacity,
                targetLevel,
                currentOutflow(),
                new ControlResult(onOffTank.getLevel(), onOffTank.getInflow(), targetLevel - onOffTank.getLevel()),
                onOffStrategy.isPumpOn(),
                onOffStrategy.getLowerLimit(targetLevel),
                onOffStrategy.getUpperLimit(targetLevel),
                new ControlResult(pidTank.getLevel(), pidTank.getInflow(), targetLevel - pidTank.getLevel()),
                states,
                onOffTank.getMetrics(),
                pidTank.getMetrics()
        );
    }

    // 켜져 있는 수도의 유출량을 모두 더한다
    // 예) 샤워(10) ON + 설거지(6) ON + 세차(15) OFF -> 16 L/min
    private double currentOutflow() {
        double sum = 0.0;
        for (OutletSpec spec : outlets) {
            if (outletOn.get(spec.outletId())) {
                sum += spec.flowRate();
            }
        }
        return sum;
    }

    private static void checkTarget(double capacity, double target) {
        if (target < 0 || target > capacity) {
            throw new IllegalArgumentException("error.target.range");
        }
    }
}
