package com.watersim.dto;

import com.watersim.simulation.ControlMetrics;
import com.watersim.simulation.SimulationConstants;
import com.watersim.simulation.SimulationSnapshot;

import java.util.List;

// 화면(JavaScript)에 JSON 으로 내려 줄 "시뮬레이션 현재 상태"
// 엔진 내부의 SimulationSnapshot 을 그대로 내보내지 않고 이 DTO 로 한 번 바꿔서 내보낸다
// (내부 구조를 바꿔도 화면과 약속한 JSON 모양은 그대로 유지하기 위해서)
//
// record : 값만 담는 읽기 전용 클래스. 변수 이름이 그대로 JSON 의 키가 된다
public record SimulationStateDTO(
        boolean running,          // 지금 실행 중인지 (false 이면 시작 전이거나 방금 종료된 상태)
        long tankId,
        double elapsedSeconds,    // 시뮬레이션 경과 시간 (초)
        double capacity,          // 물탱크 용량 (L)
        double targetLevel,       // 목표 수위 (L)
        double maxPumpFlowLpm,    // 펌프 최대 유량 (L/min)
        double outflowLpm,        // 현재 총 유출량 (L/min)
        OnOffView onOff,
        PidView pid,
        List<OutletView> outlets,
        int speed) {                // 시연 배속 (1 = 실제 시간)

    // record 안에 record 를 만들어서 JSON 을 { "onOff": { "level": .. } } 처럼 묶는다
    public record OnOffView(double level, double inflow, double error,
                            boolean pumpOn, double lowerLimit, double upperLimit,
                            MetricsView metrics) {
    }

    public record PidView(double level, double inflow, double error, MetricsView metrics) {
    }

    // 성능 지표. reachSeconds 는 아직 목표 수위에 닿지 못했으면 null (JSON 에서도 null)
    public record MetricsView(double meanAbsError, Double reachSeconds, double maxDeviation,
                              int pumpStarts, double totalInflowLiters) {
    }

    public record OutletView(long outletId, String name, int flowRate, boolean on) {
    }

    // 엔진의 상태 사진(SimulationSnapshot)을 API 응답용으로 바꾼다
    public static SimulationStateDTO from(boolean running, long tankId, SimulationSnapshot s) {
        return from(running, tankId, s, 1);
    }

    public static SimulationStateDTO from(boolean running, long tankId, SimulationSnapshot s, int speed) {
        List<OutletView> outletViews = s.outlets().stream()
                .map(o -> new OutletView(o.outletId(), o.name(), o.flowRate(), o.on()))
                .toList();

        return new SimulationStateDTO(
                running,
                tankId,
                round2(s.elapsedSeconds()),
                s.capacity(),
                s.targetLevel(),
                SimulationConstants.MAX_PUMP_FLOW_LPM,
                s.outflowLpm(),
                new OnOffView(round2(s.onOff().level()), round2(s.onOff().inflow()), round2(s.onOff().error()),
                        s.onOffPumpOn(), s.onOffLowerLimit(), s.onOffUpperLimit(), metricsView(s.onOffMetrics())),
                new PidView(round2(s.pid().level()), round2(s.pid().inflow()), round2(s.pid().error()),
                        metricsView(s.pidMetrics())),
                outletViews,
                speed);
    }

    // 엔진의 성능 지표를 API 응답용으로 바꾼다 (도달 못 했으면 -1 대신 null)
    private static MetricsView metricsView(ControlMetrics m) {
        return new MetricsView(round2(m.meanAbsError()),
                m.reachSeconds() < 0 ? null : round2(m.reachSeconds()),
                round2(m.maxDeviation()), m.pumpStarts(), round2(m.totalInflowLiters()));
    }

    // 소수 둘째 자리까지만 남긴다 (JSON 이 불필요하게 길어지지 않게)
    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
