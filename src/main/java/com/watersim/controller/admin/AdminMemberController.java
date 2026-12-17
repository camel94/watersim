package com.watersim.controller.admin;

import com.watersim.config.Messages;
import com.watersim.dto.MemberDTO;
import com.watersim.security.CustomUserDetails;
import com.watersim.service.MemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/members")
public class AdminMemberController {

    private final MemberService memberService;
    private final Messages messages;

    // 회원 목록 화면
    // @AuthenticationPrincipal : 현재 로그인한 관리자 정보. 목록에서 "본인 계정" 줄을 구분하는 데 쓴다
    @GetMapping
    public String list(@AuthenticationPrincipal CustomUserDetails admin, Model model) {
        List<MemberDTO> members = memberService.findAll();
        model.addAttribute("members", members);
        model.addAttribute("loginMemberId", admin.getMember().getMemberId());
        return "admin/member/list";
    }

    // 회원 비활성화/활성화 처리
    // 주소의 {memberId} 부분을 @PathVariable 로 받고, form 의 hidden 값(enabled)은 @RequestParam 으로 받는다
    // RedirectAttributes : redirect 한 다음 화면에 한 번만 보여줄 메시지를 담는 상자(flash)
    @PostMapping("/{memberId}/enabled")
    public String changeEnabled(@PathVariable Long memberId,
                                @RequestParam boolean enabled,
                                @AuthenticationPrincipal CustomUserDetails admin,
                                RedirectAttributes redirectAttributes) {
        try {
            int stopped = memberService.changeEnabled(memberId, enabled, admin.getMember().getMemberId());
            String message = messages.get(enabled ? "admin.members.flash.enabled" : "admin.members.flash.disabled");
            if (stopped > 0) {
                message += " " + messages.get("admin.members.flash.stopped", stopped);
            }
            redirectAttributes.addFlashAttribute("message", message);
        } catch (IllegalArgumentException e) {
            // Service 가 던진 규칙 위반 메시지를 화면에 보여준다
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
        }

        // 처리 후 목록 화면으로 다시 이동 (새로고침해도 중복 처리되지 않도록 redirect 를 쓴다)
        return "redirect:/admin/members";
    }
}
