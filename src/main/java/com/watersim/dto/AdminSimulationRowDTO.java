package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

// 관리자 화면에서 "실행 중인 시뮬레이션" 한 줄을 만들 때 DB 에서 읽는 값
// simulation 테이블과 member 테이블을 join 해서 물탱크 이름과 회원 이름을 같이 가져온다
@Getter
@Setter
public class AdminSimulationRowDTO {
    private Long simulationId;
    private String tankName;
    private Long memberId;
    private String userId;       // 회원 로그인 아이디
    private String memberName;   // 회원 이름
    private LocalDateTime startedAt;
}
