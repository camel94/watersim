package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

// DTO : DB에서 가져온 데이터(member 테이블의 한 줄)를 담는 상자
// 변수 이름은 DB 컬럼명을 camelCase로 바꾼 것 (member_id -> memberId)
@Getter // lombok : 모든 변수의 getXxx() 메서드를 자동으로 만들어 준다
@Setter // lombok : 모든 변수의 setXxx() 메서드를 자동으로 만들어 준다
public class MemberDTO {
    private Long memberId;          // 회원 번호
    private String userId;          // 로그인 아이디
    private String password;        // 암호화된 비밀번호
    private String name;            // 이름
    private String role;            // 권한 (USER / ADMIN)
    private Boolean enabled;        // 사용 여부
    private LocalDateTime createdAt; // 가입일시
}