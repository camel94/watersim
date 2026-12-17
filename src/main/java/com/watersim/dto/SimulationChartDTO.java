package com.watersim.dto;

import java.util.List;

// 그래프를 그리기 위해 JavaScript 에 보내는 데이터 묶음 (JSON 으로 변환되어 응답된다)
//   history : 5초마다 찍은 상태 기록 (수위, 유입량 ...)
//   events  : 수도를 켜고 끈 기록
// record : 값만 담는 불변 클래스를 짧게 만드는 문법 (getter 를 따로 쓰지 않아도 된다)
public record SimulationChartDTO(List<SimulationHistoryDTO> history, List<OutletUsageDTO> events) {
}
