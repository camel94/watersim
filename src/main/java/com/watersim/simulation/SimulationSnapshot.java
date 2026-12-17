package com.watersim.simulation;

import java.util.List;

// 시뮬레이션의 "지금 이 순간" 상태를 사진처럼 찍어 둔 것
// 화면에 보여 줄 값은 모두 여기에 들어 있다
public record SimulationSnapshot(
        double elapsedSeconds,   // 시뮬레이션 경과 시간 (초)
        double capacity,         // 물탱크 용량 (L)
        double targetLevel,      // 목표 수위 (L)
        double outflowLpm,       // 현재 총 유출량 (L/min). 두 방식에 공통
        ControlResult onOff,     // ON/OFF 제어 결과
        boolean onOffPumpOn,     // ON/OFF 펌프가 켜져 있는지
        double onOffLowerLimit,  // ON/OFF 하한 수위
        double onOffUpperLimit,  // ON/OFF 상한 수위
        ControlResult pid,       // PID 제어 결과
        List<OutletState> outlets, // 수도별 상태
        ControlMetrics onOffMetrics, // ON/OFF 성능 지표
        ControlMetrics pidMetrics    // PID 성능 지표
) {
}