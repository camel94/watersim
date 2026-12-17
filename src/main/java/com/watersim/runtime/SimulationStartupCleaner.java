package com.watersim.runtime;

import com.watersim.service.SimulationHistoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

// 서버가 켜질 때 한 번 실행되어, 지난번에 서버가 꺼지면서 끝나지 못한 시뮬레이션 기록을 정리한다
// 실행 중인 시뮬레이션은 메모리에만 있어서 서버가 꺼지면 사라지는데, DB 에는 "실행 중(RUNNING)"으로 남아 있기 때문이다
@Component
public class SimulationStartupCleaner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulationStartupCleaner.class);

    private final SimulationHistoryService historyService;

    public SimulationStartupCleaner(SimulationHistoryService historyService) {
        this.historyService = historyService;
    }

    @Override
    public void run(ApplicationArguments args) {
        int aborted = historyService.abortUnfinished();
        if (aborted > 0) {
            log.info("서버가 꺼지면서 끝나지 못한 시뮬레이션 {}건을 ABORTED 로 표시했습니다.", aborted);
        }
    }
}
