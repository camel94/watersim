package com.watersim.runtime;

import com.watersim.simulation.SimulationEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

// 서버 전체에서 "지금 실행 중인 시뮬레이션"을 보관하고 관리하는 클래스
//   물탱크 번호 -> 실행 중인 시뮬레이션   (한 물탱크에는 시뮬레이션 1개만: 중복 실행 방지)
//
// @Component : 스프링이 객체를 딱 하나만 만들어 두고, 필요한 곳(Service 등)에 넣어 준다 (싱글톤)
//              그래서 모든 사용자의 요청과 스케줄러가 같은 manager 객체를 공유한다
// DB 를 쓰지 않는다. 실행 중인 상태는 메모리에만 있다 (NFR-009: 불필요한 DB 접근 최소화)
@Component
public class SimulationManager {

    private static final Logger log = LoggerFactory.getLogger(SimulationManager.class);

    // ConcurrentHashMap : 여러 스레드(스케줄러, 사용자 요청)가 동시에 읽고 써도 안전한 Map
    // 일반 HashMap 을 이렇게 쓰면 값이 깨지거나 예외가 발생할 수 있다
    private final Map<Long, RunningSimulation> running = new ConcurrentHashMap<>();

    // 현재 시각(나노초)을 알려 주는 시계. 평소에는 System.nanoTime 을 쓴다
    // 시계를 밖에서 바꿔 끼울 수 있게 해 둔 이유: 테스트에서 "가짜 시계"를 넣어 시간을 마음대로 흘려 보내려고
    private final LongSupplier nanoClock;

    // 스프링이 사용하는 생성자 (진짜 시계 사용)
    public SimulationManager() {
        this(System::nanoTime);
    }

    // 테스트용 생성자 (가짜 시계 사용)
    // 다른 패키지의 테스트(SimulationServiceTest 등)에서도 쓸 수 있도록 public 으로 열어 두었다
    // 생성자가 두 개여도, 스프링은 아무것도 받지 않는 위의 생성자를 사용한다
    public SimulationManager(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    // 시뮬레이션 시작. 같은 물탱크에서 이미 실행 중이면 예외가 발생한다
    public RunningSimulation start(long tankId, long memberId, SimulationEngine engine) {
        return start(tankId, memberId, engine, 1);
    }

    // 배속을 지정해서 시작한다 (1 = 실제 시간)
    public RunningSimulation start(long tankId, long memberId, SimulationEngine engine, int speed) {
        RunningSimulation simulation = new RunningSimulation(tankId, memberId, engine, nanoClock.getAsLong(), speed);

        // putIfAbsent : 이 번호가 비어 있을 때만 넣고, 이미 있으면 넣지 않고 기존 값을 돌려준다
        // "비어 있는지 확인"과 "넣기"가 한 번에 처리되어서, 두 요청이 동시에 와도 딱 하나만 성공한다
        // (확인하고 나서 넣으면, 그 사이에 다른 요청이 끼어들 수 있다)
        RunningSimulation existing = running.putIfAbsent(tankId, simulation);
        if (existing != null) {
            throw new IllegalStateException("error.sim.alreadyRunning");
        }

        log.info("시뮬레이션 시작 (tankId={}, memberId={}, 배속 {}, 실행 중 {}개)", tankId, memberId, speed, running.size());
        return simulation;
    }

    // 시뮬레이션 종료. 종료된 시뮬레이션(최종 결과가 들어 있다)을 돌려준다
    public RunningSimulation stop(long tankId) {
        // remove : 목록에서 빼면서 그 값을 돌려준다. 없으면 null
        RunningSimulation simulation = running.remove(tankId);
        if (simulation == null) {
            throw new IllegalStateException("error.sim.notRunning");
        }

        simulation.finish(nanoClock.getAsLong()); // 마지막 계산 + 수도 모두 OFF

        log.info("시뮬레이션 종료 (tankId={}, 실행 중 {}개)", tankId, running.size());
        return simulation;
    }

    // 실행 중인 시뮬레이션에 사용자의 조작(수도 ON/OFF 등)을 "지금 시점"으로 적용한다
    // 실행 중이 아니면 예외가 발생한다
    public RunningSimulation modify(long tankId, Consumer<SimulationEngine> change) {
        RunningSimulation simulation = running.get(tankId);
        if (simulation == null) {
            throw new IllegalStateException("error.sim.notRunning");
        }
        simulation.applyAtNow(nanoClock.getAsLong(), change);
        return simulation;
    }

    // 실행 중인 시뮬레이션 찾기 (없으면 비어 있는 Optional)
    public Optional<RunningSimulation> find(long tankId) {
        return Optional.ofNullable(running.get(tankId));
    }

    public boolean isRunning(long tankId) {
        return running.containsKey(tankId);
    }

    // 지금 실행 중인 모든 시뮬레이션 (관리자 화면용). 복사본이라 목록을 바꿔도 실제 실행에는 영향이 없다
    public List<RunningSimulation> findAll() {
        return List.copyOf(running.values());
    }

    // 이 회원이 실행 중인 시뮬레이션의 물탱크 번호들 (회원을 비활성화할 때 모두 종료하려고 쓴다)
    public List<Long> tankIdsOfMember(long memberId) {
        return running.values().stream()
                .filter(simulation -> simulation.getMemberId() == memberId)
                .map(RunningSimulation::getTankId)
                .toList();
    }

    public int runningCount() {
        return running.size();
    }

    // 실행 중인 모든 시뮬레이션을 "지금 시각"까지 계산한다
    // 스케줄러가 1초마다 호출한다
    public void tickAll() {
        long now = nanoClock.getAsLong();

        for (RunningSimulation simulation : running.values()) {
            try {
                simulation.tickTo(now);
            } catch (Exception e) {
                // 하나가 오류가 나도 다른 사용자의 시뮬레이션은 계속 계산되어야 한다 (NFR-010)
                // 그래서 하나씩 try-catch 로 감싸서 오류를 기록만 하고 다음으로 넘어간다
                log.error("시뮬레이션 계산 중 오류 (tankId={})", simulation.getTankId(), e);
            }
        }
    }
}
