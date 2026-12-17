package com.watersim.controller;

import com.watersim.dto.MemberSignupDTO;
import com.watersim.service.MemberService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

// 로그인 화면과 회원가입 처리를 담당한다
// (실제 로그인 처리는 Spring Security 가 하므로 여기에는 화면 보여주기만 있다)
@Controller
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    // 로그인 화면
    @GetMapping("/login")
    public String loginForm() {
        return "member/login";
    }

    // 회원가입 화면. 빈 DTO 를 model 에 담아 보내야 화면의 th:object 가 동작한다
    @GetMapping("/signup")
    public String signupForm(Model model) {
        model.addAttribute("signupDTO", new MemberSignupDTO());
        return "member/signup";
    }

    // 회원가입 처리
    // @Valid          : DTO 에 적어 둔 검증 규칙(@NotBlank 등)을 검사한다
    // BindingResult   : 검사 결과(오류 목록). 반드시 @Valid 바로 뒤에 써야 한다
    // @ModelAttribute : form 에서 보낸 값을 DTO 에 담고, 같은 이름으로 화면에 다시 전달한다
    @PostMapping("/signup")
    public String signup(@Valid @ModelAttribute("signupDTO") MemberSignupDTO dto,
                         BindingResult bindingResult) {

        // 아이디 형식이 올바를 때만 중복 검사 (rejectValue : 해당 항목에 오류 메시지를 붙인다)
        if (!bindingResult.hasFieldErrors("userId") && memberService.isUserIdDuplicated(dto.getUserId())) {
            bindingResult.rejectValue("userId", "duplicate", "이미 사용 중인 아이디입니다.");
        }

        // 비밀번호와 비밀번호 확인이 같은지 검사 (둘 다 입력 형식이 올바를 때만)
        if (!bindingResult.hasFieldErrors("password") && !bindingResult.hasFieldErrors("passwordConfirm")
                && !dto.getPassword().equals(dto.getPasswordConfirm())) {
            bindingResult.rejectValue("passwordConfirm", "mismatch", "비밀번호가 일치하지 않습니다.");
        }

        // 오류가 하나라도 있으면 저장하지 않고 가입 화면을 다시 보여준다
        if (bindingResult.hasErrors()) {
            return "member/signup";
        }

        memberService.signup(dto);

        // 가입 완료 -> 로그인 화면으로 이동 (?signup 은 로그인 화면의 성공 알림용)
        return "redirect:/login?signup";
    }
}