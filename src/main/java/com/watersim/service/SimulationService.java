package com.watersim.service;

import com.watersim.dto.MemberDTO;
import com.watersim.dto.OutletUsageDTO;
import com.watersim.dto.SimulationChartDTO;
import com.watersim.dto.SimulationHistoryDTO;
import com.watersim.dto.SimulationStateDTO;
import com.watersim.dto.WaterOutletDTO;
import com.watersim.dto.WaterTankDTO;
import com.watersim.exception.ResourceNotFoundException;
import com.watersim.mapper.MemberMapper;
import com.watersim.runtime.RunningSimulation;
import com.watersim.runtime.SimulationManager;
import com.watersim.runtime.SimulationRecorder;
import com.watersim.simulation.SimulationConstants;
import com.watersim.simulation.OutletSpec;
import com.watersim.simulation.OutletState;
import com.watersim.simulation.SimulationEngine;
import com.watersim.simulation.SimulationSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

// 시뮬레이션 시작/종료/조작/조회를 담당하는 Service
//   - 물탱크 주인 확인(소유자 검증)
//   - DB 의 물탱크/수도 정보로 엔진 만들기
//   - SimulationManager 에게 시작/종료/조작 시키기
//   - 시작/종료 시 이력 저장, 수도 조작 기록 (5-4)
@Service
public class SimulationService {

    private static final Logger log = LoggerFactory.getLogger(SimulationService.class);

    private static final String TANK_NOT_FOUND = "error.tank.notFound";

    private final WaterTankService waterTankService;
    private final SimulationManager simulationManager;
    private final SimulationHistoryService historyService;
    private final MemberMapper memberMapper; // 시작할 때 "비활성화된 회원인지" 확인하려고 쓴다

    public SimulationService(WaterTankService waterTankService,
                             SimulationManager simulationManager,
                             SimulationHistoryService historyService,
                             MemberMapper memberMapper) {
        this.waterTankService = waterTankService;
        this.simulationManager = simulationManager;
        this.historyService = historyService;
        this.memberMapper = memberMapper;
    }

    // 시뮬레이션 시작
    public SimulationStateDTO start(Long tankId, Long memberId) {
        return start(tankId, memberId, 1);
    }

    // 배속을 지정해서 시작한다. 허용된 배속(1, 5, 10, 30)이 아니면 거부한다
    public SimulationStateDTO start(Long tankId, Long memberId, int speed) {
        if (!SimulationConstants.ALLOWED_SPEEDS.contains(speed)) {
            throw new IllegalArgumentException("error.sim.speed");
        }
        WaterTankDTO tank = waterTankService.getMyTank(tankId, memberId);
        List<WaterOutletDTO> outlets = waterTankService.findOutlets(tankId, memberId);

        // 비활성화된 회원은 시작할 수 없다.
        // 로그인할 때만 확인하면, 이미 로그인해 둔 회원이 비활성화된 뒤에도 계속 시작할 수 있기 때문에 여기서도 확인한다
        MemberDTO member = memberMapper.findById(memberId);
        if (member == null || !Boolean.TRUE.equals(member.getEnabled())) {
            throw new IllegalStateException("error.member.disabled");
        }

        // 먼저 메모리에 등록한다. 같은 물탱크가 이미 실행 중이면 여기서 IllegalStateException 이 발생한다
        RunningSimulation simulation = simulationManager.start(tankId, memberId, buildEngine(tank, outlets), speed);

        try {
            // 그다음 DB 에 시작 기록을 남긴다
            simulation.setSimulationId(historyService.recordStart(tank, memberId, simulation.getStartedAt()));
        } catch (RuntimeException e) {
            // 기록을 남기지 못했다면 시작하지 않은 것으로 되돌린다 (기록 없는 시뮬레이션이 돌아가지 않게)
            simulationManager.stop(tankId);
            throw e;
        }
        return SimulationStateDTO.from(true, tankId, simulation.getEngine().snapshot(), simulation.getSpeed());
    }

    // 시뮬레이션 종료 (종료 시점의 최종 상태를 돌려준다)
    public SimulationStateDTO stop(Long tankId, Long memberId) {
        requireMyRunning(tankId, memberId); // 내 시뮬레이션이 아니면 종료할 수 없다

        RunningSimulation stopped = simulationManager.stop(tankId); // 메모리에서 종료 (마지막 계산, 수도 OFF)
        historyService.recordFinish(stopped);                       // 결과와 기록을 DB 에 저장
        return SimulationStateDTO.from(false, tankId, stopped.getEngine().snapshot(), stopped.getSpeed());
    }

    // 관리자가 시뮬레이션을 강제로 종료한다. 회원 본인의 종료(stop)와 같은 방식으로 결과를 이력에 저장한다
    // 주인 확인을 하지 않는 이유: 관리자 전용 기능이고, 호출하는 쪽(관리자 컨트롤러)이 ADMIN 권한을 이미 확인했기 때문이다
    // 실행 중이 아니면 IllegalStateException
    public void forceStop(Long tankId) {
        RunningSimulation stopped = simulationManager.stop(tankId);
        historyService.recordFinish(stopped);
    }

    // 한 회원이 실행 중인 시뮬레이션을 모두 종료한다 (관리자가 회원을 비활성화할 때 쓴다). 종료한 개수를 돌려준다
    //   하나를 종료하다 실패해도 나머지는 계속 종료한다 (한 건의 오류가 다른 종료를 막지 않게)
    public int stopAllOfMember(Long memberId) {
        int stopped = 0;
        for (long tankId : simulationManager.tankIdsOfMember(memberId)) {
            RunningSimulation simulation;
            try {
                simulation = simulationManager.stop(tankId);
            } catch (IllegalStateException e) {
                continue; // 그 사이에 본인이 먼저 종료했다. 할 일이 없다
            }
            stopped++;
            try {
                historyService.recordFinish(simulation); // 지금까지의 결과를 이력으로 저장한다
            } catch (RuntimeException e) {
                // 저장에 실패해도 시뮬레이션은 이미 종료되었다. 이력 행은 RUNNING 으로 남지만, 서버를 다시 시작할 때 ABORTED 로 정리된다
                log.error("종료한 시뮬레이션의 이력 저장 실패 (tankId={})", tankId, e);
            }
        }
        return stopped;
    }

    // 수도 켜기/끄기 (on = true 이면 켜고, false 이면 끈다)
    public SimulationStateDTO setOutlet(Long tankId, Long outletId, boolean on, Long memberId) {
        RunningSimulation running = requireMyRunning(tankId, memberId);

        // modify : 지금 시점까지 먼저 계산한 뒤에, 아래의 변경을 적용한다
        RunningSimulation simulation = simulationManager.modify(tankId, engine -> {
            SimulationSnapshot before = engine.snapshot();
            OutletState outlet = before.outlets().stream()
                    .filter(o -> o.outletId() == outletId)
                    .findFirst()
                    .orElse(null);

            engine.setOutletOn(outletId, on); // 이 물탱크에 없는 수도이면 IllegalArgumentException

            // 실제로 상태가 바뀐 경우에만 기록한다 (이미 켜진 수도를 또 켜라고 해도 기록은 늘지 않는다)
            if (outlet != null && outlet.on() != on) {
                running.getRecorder().addOutletEvent(before.elapsedSeconds(), outletId, outlet.name(), on);
            }
        });
        return SimulationStateDTO.from(true, tankId, simulation.getEngine().snapshot(), simulation.getSpeed());
    }

    // 목표 수위 변경 (시뮬레이션 중에만 가능하고, 물탱크에 저장된 설정은 바뀌지 않는다)
    public SimulationStateDTO changeTarget(Long tankId, int targetLevel, Long memberId) {
        requireMyRunning(tankId, memberId);

        RunningSimulation simulation = simulationManager.modify(tankId, engine -> engine.setTargetLevel(targetLevel));
        return SimulationStateDTO.from(true, tankId, simulation.getEngine().snapshot(), simulation.getSpeed());
    }

    // 현재 상태 조회 (화면이 1초마다 호출한다)
    public SimulationStateDTO getState(Long tankId, Long memberId) {
        Optional<RunningSimulation> running = simulationManager.find(tankId);

        if (running.isPresent()) {
            RunningSimulation simulation = running.get();
            // 실행 중일 때는 DB 를 조회하지 않고, 시작할 때 메모리에 적어 둔 주인(memberId)으로 확인한다 (NFR-009)
            if (simulation.getMemberId() != memberId) {
                throw new ResourceNotFoundException(TANK_NOT_FOUND);
            }
            return SimulationStateDTO.from(true, tankId, simulation.getEngine().snapshot(), simulation.getSpeed());
        }

        WaterTankDTO tank = waterTankService.getMyTank(tankId, memberId);
        List<WaterOutletDTO> outlets = waterTankService.findOutlets(tankId, memberId);
        return SimulationStateDTO.from(false, tankId, buildEngine(tank, outlets).snapshot());
    }

    // 실행 중인 시뮬레이션의 "지금까지의 기록" (화면을 새로고침해도 그래프를 이어서 그리려고 쓴다)
    //   메모리의 기록(SimulationRecorder)을 읽을 뿐이라 DB 를 조회하지 않는다.
    //   실행 중이 아니면 빈 기록을 돌려준다 (그래도 내 물탱크인지는 먼저 확인한다)
    public SimulationChartDTO getLiveChart(Long tankId, Long memberId) {
        Optional<RunningSimulation> running = simulationManager.find(tankId);

        if (running.isEmpty()) {
            waterTankService.getMyTank(tankId, memberId); // 남의 물탱크이면 여기서 404
            return new SimulationChartDTO(List.of(), List.of());
        }
        if (running.get().getMemberId() != memberId) {
            throw new ResourceNotFoundException(TANK_NOT_FOUND);
        }

        SimulationRecorder recorder = running.get().getRecorder();
        List<SimulationHistoryDTO> history = recorder.points().stream().map(SimulationService::toHistory).toList();
        List<OutletUsageDTO> events = recorder.outletEvents().stream().map(SimulationService::toEvent).toList();
        return new SimulationChartDTO(history, events);
    }

    // 메모리 기록(Point) -> 이력 화면과 같은 모양(SimulationHistoryDTO) 으로 바꾼다. 그래프 스크립트를 같은 방식으로 쓰려고
    private static SimulationHistoryDTO toHistory(SimulationRecorder.Point p) {
        SimulationHistoryDTO h = new SimulationHistoryDTO();
        h.setElapsedSec(p.elapsedSeconds());
        h.setTargetLevel(p.targetLevel());
        h.setOnoffLevel(p.onOffLevel());
        h.setPidLevel(p.pidLevel());
        h.setOnoffInflow(p.onOffInflow());
        h.setPidInflow(p.pidInflow());
        h.setOutflow(p.outflowLpm());
        h.setOnoffPumpOn(p.onOffPumpOn());
        return h;
    }

    private static OutletUsageDTO toEvent(SimulationRecorder.OutletEvent e) {
        OutletUsageDTO o = new OutletUsageDTO();
        o.setOutletId(e.outletId());
        o.setOutletName(e.outletName());
        o.setAction(e.on() ? "ON" : "OFF");
        o.setElapsedSec(e.elapsedSeconds());
        return o;
    }

    // "내가 실행 중인 시뮬레이션"을 찾는다
    //   - 실행 중이고 내 것이면 돌려준다 (DB 조회 없음)
    //   - 실행 중인데 남의 것이면 404 (존재 자체를 알려 주지 않는다)
    //   - 실행 중이 아니면, 먼저 내 물탱크인지 DB 로 확인하고 (남의 것이면 404) 내 것이면 "실행 중이 아님" 예외
    private RunningSimulation requireMyRunning(Long tankId, Long memberId) {
        Optional<RunningSimulation> running = simulationManager.find(tankId);

        if (running.isPresent()) {
            if (running.get().getMemberId() != memberId) {
                throw new ResourceNotFoundException(TANK_NOT_FOUND);
            }
            return running.get();
        }

        waterTankService.getMyTank(tankId, memberId);
        throw new IllegalStateException("error.sim.notRunning");
    }

    // DB 에서 읽은 물탱크/수도 정보로 계산 엔진을 만든다
    private SimulationEngine buildEngine(WaterTankDTO tank, List<WaterOutletDTO> outlets) {
        List<OutletSpec> specs = outlets.stream()
                .map(o -> new OutletSpec(o.getOutletId(), o.getName(), o.getFlowRate()))
                .toList();
        return new SimulationEngine(tank.getCapacity(), tank.getInitialLevel(), tank.getTargetLevel(), specs);
    }
}
