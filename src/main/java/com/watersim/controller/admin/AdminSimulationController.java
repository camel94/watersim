package com.watersim.controller.admin;

import com.watersim.config.Messages;
import com.watersim.service.AdminSimulationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// 관리자: 시뮬레이션 현황 화면 (/admin/simulations)
// /admin/** 은 SecurityConfig 에서 ADMIN 권한만 접근하도록 이미 막혀 있다
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/simulations")
public class AdminSimulationController {

    private final AdminSimulationService adminSimulationService;
    private final Messages messages;

    // 현황 화면: 통계 + 지금 실행 중인 목록
    @GetMapping
    public String list(Model model) {
        model.addAttribute("stats", adminSimulationService.getStats());
        model.addAttribute("running", adminSimulationService.findRunning());
        return "admin/simulation/list";
    }

    // 강제 종료 (데이터를 바꾸는 요청이라 POST)
    @PostMapping("/{tankId}/stop")
    public String forceStop(@PathVariable Long tankId, RedirectAttributes redirectAttributes) {
        try {
            adminSimulationService.forceStop(tankId);
            redirectAttributes.addFlashAttribute("message", messages.get("admin.sim.flash.stopped"));
        } catch (IllegalStateException e) {
            // 화면을 보는 사이에 이미 종료된 경우
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
        }
        return "redirect:/admin/simulations";
    }
}
