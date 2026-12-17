package com.watersim.controller.api;

import com.watersim.dto.SimulationChartDTO;
import com.watersim.security.CustomUserDetails;
import com.watersim.service.SimulationRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 그래프용 데이터 API  GET /api/simulations/5/chart
// 내 이력이 아니면 404 (ApiExceptionHandler 가 JSON 으로 바꿔 준다)
@RestController
@RequestMapping("/api/simulations")
@RequiredArgsConstructor
public class SimulationRecordApiController {

    private final SimulationRecordService recordService;

    @GetMapping("/{simulationId}/chart")
    public SimulationChartDTO chart(@PathVariable Long simulationId,
                                    @AuthenticationPrincipal CustomUserDetails user) {
        return recordService.getChartData(simulationId, user.getMember().getMemberId());
    }
}
