package com.watersim.controller.api;

import com.watersim.dto.SimulationChartDTO;
import com.watersim.dto.SimulationStateDTO;
import com.watersim.security.CustomUserDetails;
import com.watersim.service.SimulationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 시뮬레이션 API (JavaScript 가 호출하고 JSON 으로 응답한다)
//
// @RestController : 지금까지 쓴 @Controller 와 달리, 반환한 객체를 화면(html)이 아니라 JSON 으로 만들어 응답한다
// 모든 응답은 "변경이 반영된 최신 상태"(SimulationStateDTO)라서, 화면은 응답을 받자마자 그대로 다시 그리면 된다
//
// 주소 앞부분의 {tankId} 는 @PathVariable 로 받는다. 주인 확인에 쓰는 회원 번호는 주소가 아니라
// 로그인 정보(@AuthenticationPrincipal)에서 꺼내므로, 다른 사람 번호를 보낼 방법이 없다
@RestController
@RequestMapping("/api/tanks/{tankId}/simulation")
@RequiredArgsConstructor
public class SimulationApiController {

    private final SimulationService simulationService;

    // 현재 상태 조회  GET /api/tanks/1/simulation/state
    @GetMapping("/state")
    public SimulationStateDTO state(@PathVariable Long tankId,
                                    @AuthenticationPrincipal CustomUserDetails user) {
        return simulationService.getState(tankId, memberId(user));
    }

    // 실행 중인 시뮬레이션의 지금까지 기록 (그래프용)  GET /api/tanks/1/simulation/chart
    @GetMapping("/chart")
    public SimulationChartDTO chart(@PathVariable Long tankId,
                                    @AuthenticationPrincipal CustomUserDetails user) {
        return simulationService.getLiveChart(tankId, memberId(user));
    }

    // 시작  POST /api/tanks/1/simulation/start?speed=10  (speed 는 시연 배속. 생략하면 1)
    @PostMapping("/start")
    public SimulationStateDTO start(@PathVariable Long tankId,
                                    @RequestParam(defaultValue = "1") int speed,
                                    @AuthenticationPrincipal CustomUserDetails user) {
        return simulationService.start(tankId, memberId(user), speed);
    }

    // 종료  POST /api/tanks/1/simulation/stop
    @PostMapping("/stop")
    public SimulationStateDTO stop(@PathVariable Long tankId,
                                   @AuthenticationPrincipal CustomUserDetails user) {
        return simulationService.stop(tankId, memberId(user));
    }

    // 수도 켜기/끄기  POST /api/tanks/1/simulation/outlets/3?on=true
    // "토글(뒤집기)"이 아니라 "켜라/꺼라"를 값으로 보낸다. 버튼을 연타하거나 요청이 겹쳐도 결과가 같아서 더 안전하다
    @PostMapping("/outlets/{outletId}")
    public SimulationStateDTO setOutlet(@PathVariable Long tankId,
                                        @PathVariable Long outletId,
                                        @RequestParam boolean on,
                                        @AuthenticationPrincipal CustomUserDetails user) {
        return simulationService.setOutlet(tankId, outletId, on, memberId(user));
    }

    // 목표 수위 변경  POST /api/tanks/1/simulation/target-level?targetLevel=800
    @PostMapping("/target-level")
    public SimulationStateDTO changeTarget(@PathVariable Long tankId,
                                           @RequestParam int targetLevel,
                                           @AuthenticationPrincipal CustomUserDetails user) {
        return simulationService.changeTarget(tankId, targetLevel, memberId(user));
    }

    // 로그인한 회원의 번호를 꺼내는 도우미 메서드
    private Long memberId(CustomUserDetails user) {
        return user.getMember().getMemberId();
    }
}
