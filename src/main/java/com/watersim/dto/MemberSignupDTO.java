package com.watersim.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

// 회원가입 화면에서 입력한 값을 담는 DTO
// 변수 위의 어노테이션(@NotBlank 등)이 "입력값 검증 규칙"이다.
// Controller 에서 @Valid 를 붙이면 이 규칙을 자동으로 검사하고,
// 규칙에 어긋나면 message 의 문구가 화면에 표시된다.
@Getter
@Setter
public class MemberSignupDTO {

    // @NotBlank : 비어 있거나 공백뿐이면 안 된다
    // @Pattern  : 정규식(문자 규칙)에 맞아야 한다. 여기서는 영문/숫자 4~20자
    @NotBlank(message = "아이디를 입력하세요.")
    @Pattern(regexp = "^[a-zA-Z0-9]{4,20}$", message = "아이디는 영문, 숫자 4~20자로 입력하세요.")
    private String userId;

    // @Size : 글자 수 범위
    @NotBlank(message = "비밀번호를 입력하세요.")
    @Size(min = 4, max = 20, message = "비밀번호는 4~20자로 입력하세요.")
    private String password;

    @NotBlank(message = "비밀번호 확인을 입력하세요.")
    private String passwordConfirm;

    @NotBlank(message = "이름을 입력하세요.")
    @Size(max = 20, message = "이름은 20자 이하로 입력하세요.")
    private String name;
}
