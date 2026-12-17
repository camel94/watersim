package com.watersim.service;

import com.watersim.dto.AdminRunningSimulationDTO;
import com.watersim.dto.AdminSimulationRowDTO;
import com.watersim.dto.SimulationStatsDTO;
import com.watersim.mapper.AdminSimulationMapper;
import com.watersim.runtime.RunningSimulation;
import com.watersim.runtime.SimulationManager;
import com.watersim.simulation.SimulationSnapshot;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 관리자용 시뮬레이션 Service: 실행 중 목록, 강제 종료, 통계
@Service
public class AdminSimulationService {

    private final SimulationManager simulationManager;
    private final AdminSimulationMapper adminMapper;
    private final SimulationService simulationService;

    public AdminSimulationService(SimulationManager simulationManager,
                                  AdminSimulationMapper adminMapper,
                                  SimulationService simulationService) {
        this.simulationManager = simulationManager;
        this.adminMapper = adminMapper;
        this.simulationService = simulationService;
    }

    // 지금 실행 중인 시뮬레이션 목록 (먼저 시작한 것부터)
    //   "무엇이 실행 중인가"는 메모리(SimulationManager)가 정확하다. DB 에는 RUNNING 으로 남은 오래된 행이 있을 수 있다.
    //   그래서 메모리에서 목록을 만들고, DB 에서는 물탱크 이름과 회원 정보만 보충한다
    public List<AdminRunningSimulationDTO> findRunning() {
        List<RunningSimulation> running = simulationManager.findAll();

        List<Long> ids = running.stream()
                .map(RunningSimulation::getSimulationId)
                .filter(id -> id != null)
                .toList();
        if (ids.isEmpty()) {
            return List.of(); // 빈 목록으로 DB 를 조회하면 SQL 이 깨지므로 조회하지 않는다
        }

        Map<Long, AdminSimulationRowDTO> rows = new HashMap<>();
        for (AdminSimulationRowDTO row : adminMapper.findRowsByIds(ids)) {
            rows.put(row.getSimulationId(), row);
        }

        return running.stream()
                .filter(simulation -> rows.containsKey(simulation.getSimulationId()))
                .map(simulation -> toView(simulation, rows.get(simulation.getSimulationId())))
                .sorted(Comparator.comparing(AdminRunningSimulationDTO::startedAt))
                .toList();
    }

    // 통계. DB 집계 + 지금 실행 중인 개수(메모리)
    public SimulationStatsDTO getStats() {
        SimulationStatsDTO stats = adminMapper.selectStats();
        stats.setRunningCount(simulationManager.runningCount());
        return stats;
    }

    // 강제 종료. 실행 중이 아니면 IllegalStateException (이미 끝났거나 번호가 틀림)
    public void forceStop(Long tankId) {
        simulationService.forceStop(tankId);
    }

    private AdminRunningSimulationDTO toView(RunningSimulation simulation, AdminSimulationRowDTO row) {
        SimulationSnapshot snapshot = simulation.getEngine().snapshot();
        return new AdminRunningSimulationDTO(
                simulation.getTankId(),
                simulation.getSimulationId(),
                row.getTankName(),
                row.getUserId(),
                row.getMemberName(),
                simulation.getStartedAt(),
                snapshot.elapsedSeconds(),
                snapshot.targetLevel(),
                snapshot.onOff().level(),
                snapshot.pid().level());
    }
}
