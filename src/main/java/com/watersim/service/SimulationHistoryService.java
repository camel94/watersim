package com.watersim.service;

import com.watersim.dto.OutletUsageDTO;
import com.watersim.dto.SimulationDTO;
import com.watersim.dto.SimulationHistoryDTO;
import com.watersim.dto.WaterTankDTO;
import com.watersim.mapper.OutletUsageMapper;
import com.watersim.mapper.SimulationHistoryMapper;
import com.watersim.mapper.SimulationMapper;
import com.watersim.runtime.RunningSimulation;
import com.watersim.runtime.SimulationRecorder;
import com.watersim.simulation.ControlMetrics;
import com.watersim.simulation.SimulationSnapshot;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

// 시뮬레이션 이력을 DB 에 저장하는 Service
//   시작할 때 : simulation 에 "실행 중" 한 줄 저장
//   종료할 때 : 그 줄을 결과로 갱신하고, 메모리에 쌓아 둔 상태 기록과 수도 기록을 한꺼번에 저장
@Service
public class SimulationHistoryService {

    private static final int BATCH_SIZE = 1000; // 한 번의 insert 로 저장할 최대 줄 수

    private final SimulationMapper simulationMapper;
    private final SimulationHistoryMapper historyMapper;
    private final OutletUsageMapper outletUsageMapper;

    public SimulationHistoryService(SimulationMapper simulationMapper,
                                    SimulationHistoryMapper historyMapper,
                                    OutletUsageMapper outletUsageMapper) {
        this.simulationMapper = simulationMapper;
        this.historyMapper = historyMapper;
        this.outletUsageMapper = outletUsageMapper;
    }

    // 시작 기록을 저장하고, 생성된 시뮬레이션 번호를 돌려준다
    public Long recordStart(WaterTankDTO tank, Long memberId, LocalDateTime startedAt) {
        SimulationDTO row = new SimulationDTO();
        row.setTankId(tank.getTankId());
        row.setMemberId(memberId);
        row.setTankName(tank.getName());       // 이름은 그때의 값을 복사해 둔다 (나중에 바꾸거나 삭제해도 이력에는 남는다)
        row.setStatus("RUNNING");
        row.setStartedAt(startedAt);
        row.setCapacity(tank.getCapacity());
        row.setInitialLevel(tank.getInitialLevel());
        row.setTargetLevel(tank.getTargetLevel());

        simulationMapper.insert(row);          // 저장하면 row.getSimulationId() 에 번호가 채워진다
        return row.getSimulationId();
    }

    // 종료 결과와 기록을 저장한다
    // @Transactional : 요약 갱신 + 상태 기록 + 수도 기록을 한 묶음으로 처리한다
    //                  중간에 오류가 나면 전부 취소되어, 요약만 저장되고 기록은 없는 절반짜리 이력이 남지 않는다
    @Transactional
    public void recordFinish(RunningSimulation simulation) {
        Long simulationId = simulation.getSimulationId();
        if (simulationId == null) {
            throw new IllegalStateException("error.history.noId");
        }

        SimulationSnapshot last = simulation.getEngine().snapshot();
        SimulationDTO summary = new SimulationDTO();
        summary.setSimulationId(simulationId);
        summary.setStatus("STOPPED");
        summary.setEndedAt(simulation.getEndedAt());
        summary.setElapsedSec(last.elapsedSeconds());
        summary.setOnoffFinalLevel(last.onOff().level());
        summary.setPidFinalLevel(last.pid().level());

        // 성능 지표도 함께 저장한다. 목표에 닿지 못했으면(-1) 도달 시간은 null 로 저장한다
        ControlMetrics onOff = last.onOffMetrics();
        summary.setOnoffMae(onOff.meanAbsError());
        summary.setOnoffReachSec(onOff.reachSeconds() < 0 ? null : onOff.reachSeconds());
        summary.setOnoffMaxDev(onOff.maxDeviation());
        summary.setOnoffPumpStarts(onOff.pumpStarts());
        summary.setOnoffTotalInflow(onOff.totalInflowLiters());
        ControlMetrics pid = last.pidMetrics();
        summary.setPidMae(pid.meanAbsError());
        summary.setPidReachSec(pid.reachSeconds() < 0 ? null : pid.reachSeconds());
        summary.setPidMaxDev(pid.maxDeviation());
        summary.setPidPumpStarts(pid.pumpStarts());
        summary.setPidTotalInflow(pid.totalInflowLiters());
        if (simulationMapper.finish(summary) == 0) {
            throw new IllegalStateException("error.history.notFoundOrDone");
        }

        List<SimulationHistoryDTO> histories = simulation.getRecorder().points().stream()
                .map(SimulationHistoryService::toHistory)
                .toList();
        // 한 번에 너무 많은 줄을 보내지 않도록 1000줄씩 나눠서 저장한다
        for (int from = 0; from < histories.size(); from += BATCH_SIZE) {
            historyMapper.insertAll(simulationId, histories.subList(from, Math.min(from + BATCH_SIZE, histories.size())));
        }

        List<OutletUsageDTO> events = simulation.getRecorder().outletEvents().stream()
                .map(SimulationHistoryService::toUsage)
                .toList();
        for (int from = 0; from < events.size(); from += BATCH_SIZE) {
            outletUsageMapper.insertAll(simulationId, events.subList(from, Math.min(from + BATCH_SIZE, events.size())));
        }
    }

    // 서버가 켜질 때 호출한다. 이전에 서버가 꺼지면서 끝나지 못한 기록(RUNNING)을 ABORTED 로 바꾼다
    public int abortUnfinished() {
        return simulationMapper.abortAllRunning();
    }

    private static SimulationHistoryDTO toHistory(SimulationRecorder.Point p) {
        SimulationHistoryDTO dto = new SimulationHistoryDTO();
        dto.setElapsedSec(p.elapsedSeconds());
        dto.setTargetLevel(p.targetLevel());
        dto.setOnoffLevel(p.onOffLevel());
        dto.setPidLevel(p.pidLevel());
        dto.setOnoffInflow(p.onOffInflow());
        dto.setPidInflow(p.pidInflow());
        dto.setOutflow(p.outflowLpm());
        dto.setOnoffPumpOn(p.onOffPumpOn());
        return dto;
    }

    private static OutletUsageDTO toUsage(SimulationRecorder.OutletEvent e) {
        OutletUsageDTO dto = new OutletUsageDTO();
        dto.setOutletId(e.outletId());
        dto.setOutletName(e.outletName());
        dto.setAction(e.on() ? "ON" : "OFF");
        dto.setElapsedSec(e.elapsedSeconds());
        return dto;
    }
}
