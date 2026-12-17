package com.watersim.simulation;

// 수도의 고정 정보 (번호, 이름, 분당 유출량)
// record : 값을 담아 두기만 하는 읽기 전용 클래스를 짧게 만드는 문법이다
//          getter 대신 spec.name() 처럼 변수 이름 그대로 값을 꺼낸다
public record OutletSpec(long outletId, String name, int flowRate) {
}