package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

// outlet_usage_history 테이블의 한 줄 (수도를 켜고 끈 순간)
@Getter
@Setter
public class OutletUsageDTO {
    private Long eventId;
    private Long simulationId;
    private Long outletId;
    private String outletName;
    private String action;       // ON / OFF
    private Double elapsedSec;
}
