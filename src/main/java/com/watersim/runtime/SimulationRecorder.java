package com.watersim.runtime;

import com.watersim.simulation.SimulationSnapshot;

import java.util.ArrayList;
import java.util.List;

// 실행 중인 시뮬레이션의 "기록"을 메모리에 모아 두는 클래스
//   - 일정한 간격(5초)마다 상태를 한 줄씩 기록한다 (그래프의 점이 된다)
//   - 수도를 켜고 끈 순간을 기록한다
// 실행 중에는 DB 에 쓰지 않고 여기에만 쌓다가, 종료할 때 한꺼번에 DB 에 저장한다 (NFR-009: DB 접근 최소화)
// synchronized : 스케줄러(기록)와 사용자 요청(수도 기록)이 동시에 건드려도 안전하게
public class SimulationRecorder {

    public static final double SAMPLE_INTERVAL_SECONDS = 5.0; // 기록 간격 (시뮬레이션 경과 시간 기준)
    public static final int MAX_SAMPLES = 20_000;             // 기록 최대 개수 (약 27시간). 너무 오래 켜 둬도 메모리가 무한히 늘지 않게

    // 상태 기록 한 줄
    public record Point(double elapsedSeconds, double targetLevel,
                        double onOffLevel, double pidLevel,
                        double onOffInflow, double pidInflow,
                        double outflowLpm, boolean onOffPumpOn) {
    }

    // 수도를 켜고 끈 기록 한 줄
    public record OutletEvent(double elapsedSeconds, long outletId, String outletName, boolean on) {
    }

    private final List<Point> points = new ArrayList<>();
    private final List<OutletEvent> events = new ArrayList<>();
    private double nextSampleAt = 0.0; // 다음 기록 시각 (경과 시간)

    // 기록할 때가 되었으면 한 줄 기록한다. 아직이면 아무것도 하지 않는다
    public synchronized void sampleIfDue(SimulationSnapshot snapshot) {
        double elapsed = snapshot.elapsedSeconds();
        if (elapsed + 1e-9 < nextSampleAt) {
            return;
        }
        add(snapshot, false);

        // 다음 기록 시각을 "지금 시각 이후의 가장 가까운 5초 배수"로 옮긴다
        // (서버가 30초 밀렸다가 한 번에 계산해도 그 사이를 한 줄로만 기록하고 다음은 정상 간격으로 이어진다)
        while (nextSampleAt <= elapsed + 1e-9) {
            nextSampleAt += SAMPLE_INTERVAL_SECONDS;
        }
    }

    // 종료 시점의 마지막 상태를 기록한다. 방금 기록한 시각과 같으면 중복해서 기록하지 않는다
    public synchronized void sampleFinal(SimulationSnapshot snapshot) {
        if (points.isEmpty() || snapshot.elapsedSeconds() > points.get(points.size() - 1).elapsedSeconds() + 1e-9) {
            add(snapshot, true);
        }
    }

    public synchronized void addOutletEvent(double elapsedSeconds, long outletId, String outletName, boolean on) {
        events.add(new OutletEvent(elapsedSeconds, outletId, outletName, on));
    }

    public synchronized List<Point> points() {
        return List.copyOf(points);   // 복사본을 돌려준다 (밖에서 원본을 건드리지 못하게)
    }

    public synchronized List<OutletEvent> outletEvents() {
        return List.copyOf(events);
    }

    // force : true 이면 최대 개수를 넘었어도 기록한다 (마지막 상태는 항상 남기려고)
    private void add(SimulationSnapshot s, boolean force) {
        if (!force && points.size() >= MAX_SAMPLES) {
            return;
        }
        points.add(new Point(s.elapsedSeconds(), s.targetLevel(),
                s.onOff().level(), s.pid().level(),
                s.onOff().inflow(), s.pid().inflow(),
                s.outflowLpm(), s.onOffPumpOn()));
    }
}
