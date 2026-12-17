package com.watersim.controller;

import com.watersim.config.Messages;
import com.watersim.dto.WaterTankDTO;
import com.watersim.dto.WaterTankFormDTO;
import com.watersim.security.CustomUserDetails;
import com.watersim.service.WaterTankService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequiredArgsConstructor
@RequestMapping("/tanks")
public class WaterTankController {

    private final WaterTankService waterTankService;
    private final Messages messages; // 선택한 언어(한국어/일본어)의 메시지를 꺼낸다

    // 내 물탱크 목록 화면 (/tanks)
    @GetMapping
    public String list(@AuthenticationPrincipal CustomUserDetails user, Model model) {
        Long memberId = user.getMember().getMemberId();
        List<WaterTankDTO> tanks = waterTankService.findByMemberId(memberId);
        model.addAttribute("tanks", tanks);
        model.addAttribute("runningTankIds", waterTankService.findRunningTankIds(memberId)); // "실행 중" 표시용
        model.addAttribute("maxTanks", WaterTankService.MAX_TANKS_PER_MEMBER);
        return "tank/list";
    }

    // 물탱크 등록 화면 (/tanks/new)
    @GetMapping("/new")
    public String createForm(@AuthenticationPrincipal CustomUserDetails user,
                             Model model, RedirectAttributes redirectAttributes) {
        if (waterTankService.isLimitReached(user.getMember().getMemberId())) {
            redirectAttributes.addFlashAttribute("error",
                    messages.get("error.tank.max", WaterTankService.MAX_TANKS_PER_MEMBER));
            return "redirect:/tanks";
        }

        model.addAttribute("tankForm", new WaterTankFormDTO());
        return "tank/form";
    }

    // 물탱크 등록 처리
    @PostMapping
    public String create(@AuthenticationPrincipal CustomUserDetails user,
                         @Valid @ModelAttribute("tankForm") WaterTankFormDTO form,
                         BindingResult bindingResult,
                         RedirectAttributes redirectAttributes) {

        validateLevels(form, bindingResult);

        if (bindingResult.hasErrors()) {
            return "tank/form";
        }

        try {
            waterTankService.register(user.getMember().getMemberId(), form);
        } catch (IllegalArgumentException e) {
            // 등록에서 나올 수 있는 IllegalArgumentException 은 "최대 개수 초과"이다.
            // reject(코드, 인자, 기본문구): 코드(메시지 키)로 선택한 언어의 문구를 찾고, {0} 에는 최대 개수가 들어간다
            bindingResult.reject(e.getMessage(), new Object[]{WaterTankService.MAX_TANKS_PER_MEMBER}, e.getMessage());
            return "tank/form";
        }

        redirectAttributes.addFlashAttribute("message", messages.get("tank.flash.registered"));
        return "redirect:/tanks";
    }

    // 물탱크 상세 화면 (/tanks/3)
    @GetMapping("/{tankId}")
    public String detail(@PathVariable Long tankId,
                         @AuthenticationPrincipal CustomUserDetails user,
                         Model model, RedirectAttributes redirectAttributes) {
        Long memberId = user.getMember().getMemberId();

        try {
            WaterTankDTO tank = waterTankService.getMyTank(tankId, memberId);
            model.addAttribute("tank", tank);
            model.addAttribute("outlets", waterTankService.findOutlets(tankId, memberId));
            return "tank/detail";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/tanks";
        }
    }

    // 물탱크 수정 화면 (/tanks/3/edit)
    @GetMapping("/{tankId}/edit")
    public String editForm(@PathVariable Long tankId,
                           @AuthenticationPrincipal CustomUserDetails user,
                           Model model, RedirectAttributes redirectAttributes) {
        try {
            // 내 물탱크가 아니면 여기서 예외가 발생한다
            WaterTankDTO tank = waterTankService.getMyTank(tankId, user.getMember().getMemberId());
            // 실행 중이면 수정 화면에 들어가기 전에 막는다 (입력을 다 하고 나서야 거부되면 불편하다)
            waterTankService.requireNotRunning(tankId, user.getMember().getMemberId());

            // 기존 값을 입력 폼 DTO 에 미리 채워서 보낸다 -> 화면의 입력칸에 기존 값이 들어 있게 된다
            WaterTankFormDTO form = new WaterTankFormDTO();
            form.setName(tank.getName());
            form.setCapacity(tank.getCapacity());
            form.setInitialLevel(tank.getInitialLevel());
            form.setTargetLevel(tank.getTargetLevel());

            model.addAttribute("tankForm", form);
            model.addAttribute("tankId", tankId);
            return "tank/edit";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/tanks";
        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/tanks/" + tankId;
        }
    }

    // 물탱크 수정 처리
    @PostMapping("/{tankId}/edit")
    public String update(@PathVariable Long tankId,
                         @AuthenticationPrincipal CustomUserDetails user,
                         @Valid @ModelAttribute("tankForm") WaterTankFormDTO form,
                         BindingResult bindingResult,
                         Model model, RedirectAttributes redirectAttributes) {

        validateLevels(form, bindingResult);

        if (bindingResult.hasErrors()) {
            // 수정 화면을 다시 보여줄 때도 화면이 쓰는 물탱크 번호를 model 에 담아 줘야 한다
            model.addAttribute("tankId", tankId);
            return "tank/edit";
        }

        try {
            waterTankService.update(tankId, user.getMember().getMemberId(), form);
        } catch (IllegalArgumentException e) {
            // 내 물탱크가 아닌 경우
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/tanks";
        } catch (IllegalStateException e) {
            // 시뮬레이션이 실행 중인 물탱크 (수정 불가). 상세 화면으로 돌려보내 STOP 버튼을 누를 수 있게 한다
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/tanks/" + tankId;
        }

        redirectAttributes.addFlashAttribute("message", messages.get("tank.flash.updated"));
        return "redirect:/tanks/" + tankId; // 수정한 물탱크의 상세 화면으로 이동
    }

    // 물탱크 삭제 처리 (/tanks/3/delete)
    @PostMapping("/{tankId}/delete")
    public String delete(@PathVariable Long tankId,
                         @AuthenticationPrincipal CustomUserDetails user,
                         RedirectAttributes redirectAttributes) {
        try {
            waterTankService.delete(tankId, user.getMember().getMemberId());
            redirectAttributes.addFlashAttribute("message", messages.get("tank.flash.deleted"));
        } catch (IllegalArgumentException e) {
            // 내 물탱크가 아니거나 없는 번호인 경우
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
        } catch (IllegalStateException e) {
            // 시뮬레이션이 실행 중이라 삭제할 수 없는 경우. 상세 화면으로 돌려보낸다
            redirectAttributes.addFlashAttribute("error", messages.get(e.getMessage()));
            return "redirect:/tanks/" + tankId;
        }

        // 성공하든 실패하든 목록 화면으로 이동한다 (삭제된 물탱크의 상세 화면은 더 이상 볼 수 없으므로)
        return "redirect:/tanks";
    }

    // 등록과 수정에서 같이 쓰는 검사: 초기 수위와 목표 수위는 용량을 넘을 수 없다
    // (등록 때 쓰던 코드를 이 메서드로 옮겨서 두 곳에서 같이 사용한다)
    private void validateLevels(WaterTankFormDTO form, BindingResult bindingResult) {
        // 용량 자체가 잘못 입력되었으면 비교할 수 없으므로 건너뛴다
        if (bindingResult.hasFieldErrors("capacity")) {
            return;
        }
        if (!bindingResult.hasFieldErrors("initialLevel")
                && form.getInitialLevel() > form.getCapacity()) {
            bindingResult.rejectValue("initialLevel", "overCapacity", "초기 수위는 용량을 넘을 수 없습니다.");
        }
        if (!bindingResult.hasFieldErrors("targetLevel")
                && form.getTargetLevel() > form.getCapacity()) {
            bindingResult.rejectValue("targetLevel", "overCapacity", "목표 수위는 용량을 넘을 수 없습니다.");
        }
    }
}
