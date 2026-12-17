package com.watersim.simulation;

// 수도의 현재 상태 (고정 정보 + 지금 켜져 있는지)
public record OutletState(long outletId, String name, int flowRate, boolean on) {
}