package com.watersim.runtime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 1초마다 자동으로 실행되어서, 실행 중인 모든 시뮬레이션을 계산시키는 클래스
// 이 클래스가 하는 일은 "때가 되면 manager 를 깨우는 것" 뿐이고, 실제 계산은 manager 와 엔진이 한다
@Component
public class SimulationScheduler {

    private final SimulationManager simulationManager;

    public SimulationScheduler(SimulationManager simulationManager) {
        this.simulationManager = simulationManager;
    }

    // @Scheduled(fixedRate = 1000) : 1000ms(1초) 간격으로 이 메서드를 자동 호출한다
    // 앞의 실행이 늦어져도 계산에 쓰는 시간은 "실제로 흐른 시간"이라서 시뮬레이션 시간이 어긋나지 않는다
    // (스케줄링을 켜려면 SchedulingConfig 의 @EnableScheduling 이 필요하다)
    @Scheduled(fixedRate = 1000)
    public void tick() {
        simulationManager.tickAll();
    }
}