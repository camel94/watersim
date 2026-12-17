package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

// simulation_history 테이블의 한 줄 (일정 간격으로 찍은 상태 기록)
@Getter
@Setter
public class SimulationHistoryDTO {
    private Long historyId;
    private Long simulationId;
    private Double elapsedSec;
    private Double targetLevel;
    private Double onoffLevel;
    private Double pidLevel;
    private Double onoffInflow;
    private Double pidInflow;
    private Double outflow;
    private Boolean onoffPumpOn;
}
