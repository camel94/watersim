package com.watersim.simulation;

// 제어 방식 하나(ON/OFF 또는 PID)의 성능 지표
// 두 방식을 같은 조건에서 돌린 결과를 숫자로 비교하는 데 쓴다
//
//   meanAbsError      평균 절대 오차 (MAE, L). 시간 동안 목표와 수위가 평균 얼마나 떨어져 있었는지. 작을수록 좋다
//   reachSeconds      목표 수위에 처음 닿은 시간(초). 목표 ± 용량의 0.1%(1,000L 이면 1L) 안에 들어오거나 목표를 지나친 순간.
//                     아직 못 닿았으면 -1. (ON/OFF 는 펌프를 최대로 켜서 빨리 닿고, PID 는 속도를 줄이며 천천히 닿는다)
//   maxDeviation      목표에 처음 닿은 "이후"의 최대 편차(L). 닿기 전에는 0. 닿은 뒤에 얼마나 크게 흔들렸는지를 본다
//   pumpStarts        펌프를 켠 횟수 (유입이 0 에서 양수로 바뀐 횟수). 잦은 가동은 설비에 부담이다
//   totalInflowLiters 지금까지 펌프로 넣은 물의 총량(L)
public record ControlMetrics(
        double meanAbsError,
        double reachSeconds,
        double maxDeviation,
        int pumpStarts,
        double totalInflowLiters) {
}
