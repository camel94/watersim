package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

// 관리자 화면의 통계. 대부분 DB 의 simulation 테이블을 한 번에 집계한 값이다
// (평균은 종료된 시뮬레이션이 하나도 없으면 null 이다)
@Getter
@Setter
public class SimulationStatsDTO {
    private int runningCount;        // 지금 실행 중인 개수 (메모리에서 센다. Service 가 채운다)
    private int totalCount;          // 지금까지 시작한 시뮬레이션 전체
    private int stoppedCount;        // 정상 종료
    private int abortedCount;        // 서버가 꺼져서 중단됨
    private int todayCount;          // 오늘 시작한 것

    private Double avgOnoffMae;      // 종료된 시뮬레이션의 평균 MAE (ON/OFF)
    private Double avgPidMae;
    private Double avgOnoffPumpStarts;
    private Double avgPidPumpStarts;

    private int comparableCount;     // ON/OFF 와 PID 를 비교할 수 있는 시뮬레이션 수 (둘의 MAE 가 모두 있는 것)
    private int pidBetterCount;      // 그중 PID 의 MAE 가 더 작았던 수
}
