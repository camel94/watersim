package com.watersim.simulation;

// 펌프 제어 방식의 공통 규칙(인터페이스)
// 이렇게 "방식(알고리즘)"을 갈아 끼울 수 있게 만드는 구조를 전략(Strategy) 패턴이라고 부른다
// (웹의 MVC Controller 와는 이름만 비슷할 뿐 전혀 다른 것이다. 여기에는 웹과 스프링이 하나도 없다)
// ON/OFF 제어와 PID 제어는 이 규칙을 각자 다르게 구현한다
// -> 시뮬레이터는 어떤 방식인지 몰라도 "유입량을 계산해 줘"라고 요청만 하면 된다
public interface PumpControlStrategy {

    // 현재 수위와 목표 수위를 보고, 펌프가 넣어야 할 유입량(L/min)을 계산한다
    // dtSeconds : 이번 계산에 해당하는 시간 간격(초)
    double calculateInflow(double currentLevel, double targetLevel, double dtSeconds);

    // 시뮬레이터가 "실제로 들어간 유입량"을 제어기에게 알려 주는 통로
    // 탱크가 넘치지 않도록 유입량이 줄어든 경우, PID가 적분을 되돌리는 데 사용한다
    // (필요 없는 제어 방식은 비워 두면 된다)
    default void onActualInflow(double requestedInflow, double actualInflow) {
    }
}