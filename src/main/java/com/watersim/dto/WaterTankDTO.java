package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

// water_tank 테이블의 한 줄을 담는 DTO
@Getter
@Setter
public class WaterTankDTO {
    private Long tankId;             // 물탱크 번호
    private Long memberId;           // 주인(회원) 번호
    private String name;             // 물탱크 이름
    private Integer capacity;        // 용량(L)
    private Integer initialLevel;    // 초기 수위(L)
    private Integer targetLevel;     // 목표 수위(L)
    private LocalDateTime createdAt; // 등록일시
}
