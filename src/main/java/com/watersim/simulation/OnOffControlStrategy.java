package com.watersim.simulation;

// ON/OFF 제어 (히스테리시스 방식)
//   수위 <= 하한  : 펌프 ON  (최대 유량으로 공급)
//   수위 >= 상한  : 펌프 OFF (유입 0)
//   상한과 하한 사이 : 이전 상태 유지
// 상한과 하한을 다르게 두는 이유: 한 값에서만 켜고 끄면 펌프가 아주 짧은 간격으로 계속 켜졌다 꺼진다
public class OnOffControlStrategy implements PumpControlStrategy {

    private final double capacity;       // 물탱크 용량 (상한이 용량을 넘지 않게 하는 데 사용)
    private final double maxFlow;        // 펌프 최대 유량 (L/min)
    private final double hysteresisRatio; // 목표 수위 위아래 폭 (용량 대비 비율)

    private boolean pumpOn = false;      // 현재 펌프 상태. 처음에는 꺼져 있다

    public OnOffControlStrategy(double capacity, double maxFlow) {
        this(capacity, maxFlow, SimulationConstants.HYSTERESIS_RATIO);
    }

    public OnOffControlStrategy(double capacity, double maxFlow, double hysteresisRatio) {
        this.capacity = capacity;
        this.maxFlow = maxFlow;
        this.hysteresisRatio = hysteresisRatio;
    }

    @Override
    public double calculateInflow(double currentLevel, double targetLevel, double dtSeconds) {
        double lower = getLowerLimit(targetLevel);
        double upper = getUpperLimit(targetLevel);

        if (currentLevel <= lower) {
            pumpOn = true;          // 하한 이하 -> 켠다
        } else if (currentLevel >= upper) {
            pumpOn = false;         // 상한 이상 -> 끈다
        }
        // 그 사이에서는 pumpOn 을 바꾸지 않는다 (이전 상태 유지)

        return pumpOn ? maxFlow : 0.0;
    }

    // 하한 수위 = 목표 - 용량의 1%  (0 아래로는 내려가지 않는다)
    public double getLowerLimit(double targetLevel) {
        return Math.max(targetLevel - capacity * hysteresisRatio, 0.0);
    }

    // 상한 수위 = 목표 + 용량의 1%  (용량을 넘지 않는다. 목표가 용량과 같아도 가득 차면 꺼지게 하기 위함)
    public double getUpperLimit(double targetLevel) {
        return Math.min(targetLevel + capacity * hysteresisRatio, capacity);
    }

    // 지금 펌프가 켜져 있는지 (화면 표시용)
    public boolean isPumpOn() {
        return pumpOn;
    }
}