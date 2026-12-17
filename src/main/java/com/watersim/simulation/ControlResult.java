package com.watersim.simulation;

// 제어 방식 하나(ON/OFF 또는 PID)의 현재 결과
//   level   : 현재 수위 (L)
//   inflow  : 실제 유입량 (L/min)
//   error   : 목표 수위 오차 = 목표 수위 - 현재 수위 (L). 양수면 목표보다 낮다는 뜻
public record ControlResult(double level, double inflow, double error) {
}