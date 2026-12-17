package com.watersim.controller;

import com.watersim.config.Messages;
import com.watersim.dto.PageResult;
import com.watersim.dto.SimulationDTO;
import com.watersim.security.CustomUserDetails;
import com.watersim.service.SimulationRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// 시뮬레이션 이력 화면 (목록, 상세)
@Controller
@RequiredArgsConstructor
@RequestMapping("/simulations")
public class SimulationRecordController {

    private final SimulationRecordService recordService;
    private final Messages messages;

    // 내 이력 목록 (/simulations 또는 /simulations?page=2)
    // page 를 글자(String)로 받는 이유: 숫자가 아닌 값(page=abc)이 와도 오류 화면 대신 1페이지를 보여 주려고
    @GetMapping
    public String list(@AuthenticationPrincipal CustomUserDetails user,
                       @RequestParam(required = false) String page,
                       Model model) {
        PageResult<SimulationDTO> result = recordService.findPage(
                user.getMember().getMemberId(), SimulationRecordService.parsePage(page));
        model.addAttribute("page", result);
        return "simulation/list";
    }

    // 이력 상세 (/simulations/5). 그래프 데이터는 화면이 열린 뒤 JavaScript 가 API 로 따로 가져온다
    @GetMapping("/{simulationId}")
    public String detail(@PathVariable Long simulationId,
                         @AuthenticationPrincipal CustomUserDetails user,
                         Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("sim", recordService.getMine(simulationId, user.getMember().getMemberId()));
            return "simulation/detail";
        } catch (IllegalArgumentException e) {
            // 내 이력이 아니거나 없는 번호: 목록으로 보내고 메시지를 보여 준다 (물탱크 화면과 같은 방식)
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/simulations";
        }
    }
}
