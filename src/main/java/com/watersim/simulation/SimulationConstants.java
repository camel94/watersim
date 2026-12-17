package com.watersim.simulation;

import java.util.List;

// 시뮬레이션에서 쓰는 고정값(상수)을 한 곳에 모아 둔 클래스
// 값을 바꾸고 싶으면 여기만 고치면 된다
public final class SimulationConstants {

    private SimulationConstants() {
        // 상수만 담는 클래스라서 객체를 만들 필요가 없다
    }

    // ---- 물탱크 용량 범위 (L) ----
    // 이 범위에서 ON/OFF 한 주기가 약 45초~7분이라 그래프로 보기 좋다
    public static final int MIN_TANK_CAPACITY = 500;
    public static final int MAX_TANK_CAPACITY = 2000;

    // 시연용 배속. 1 이면 실제 시간과 같고, 10 이면 실제 1초에 시뮬레이션 10초가 흐른다
    // 계산 방식은 그대로이고 "흐르는 시간"만 빨라지므로 결과(수위, 지표)는 같다
    public static final List<Integer> ALLOWED_SPEEDS = List.of(1, 5, 10, 30);

    // ---- 펌프 ----
    // 펌프 최대 유입량 (L/min). 수도 4개를 모두 켠 유출량 합계(39 L/min)보다 커야 수위를 유지할 수 있다
    public static final double MAX_PUMP_FLOW_LPM = 60.0;

    // ---- 계산 ----
    // 한 번에 계산하는 시간 간격 (초)
    public static final double STEP_SECONDS = 1.0;

    // ---- ON/OFF 제어 ----
    // 목표 수위에서 위아래로 용량의 몇 %를 상한/하한으로 둘지 (0.01 = 1%)
    public static final double HYSTERESIS_RATIO = 0.01;

    // ---- PID 제어 (시뮬레이션으로 확인해 정한 시작값) ----
    public static final double PID_KP = 6.0;   // 비례: 오차 1L 당 6 L/min
    public static final double PID_KI = 0.15;  // 적분: 오차가 쌓이는 만큼 보정
    public static final double PID_KD = 10.0;  // 미분: 수위가 빨리 변할수록 출력을 억제
}
