package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

// water_outlet 테이블의 한 줄을 담는 DTO
@Getter
@Setter
public class WaterOutletDTO {
    private Long outletId;   // 수도 번호
    private Long tankId;     // 속한 물탱크 번호
    private String name;     // 수도 이름
    private Integer flowRate; // 분당 유출량(L/min)
}
