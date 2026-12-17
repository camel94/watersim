package com.watersim.simulation;

// 물탱크 1개의 수위를 계산하는 클래스
// ON/OFF 시뮬레이션과 PID 시뮬레이션은 각각 이 클래스의 객체를 하나씩 가진다 (서로 독립적인 수위)
//
// 한 번의 계산(step)에서 하는 일
//   1) 제어기에게 유입량을 물어본다
//   2) 탱크가 넘치지 않도록 유입량을 제한한다 (넘침 방지)
//   3) 수위를 계산한다:  새 수위 = 수위 + (유입량 - 유출량) / 60 x 시간(초)
//      (유량은 L/min 이고 시간은 초라서 60으로 나눈다)
//   4) 수위를 0 ~ 용량 범위로 맞춘다
public class TankSimulator {

    private final double capacity;       // 용량 (L)
    private final double maxInflow;      // 펌프 최대 유량 (L/min)
    private final PumpControlStrategy strategy;

    private double level;                // 현재 수위 (L)
    private double requestedInflow = 0;  // 제어기가 요청한 유입량 (L/min)
    private double inflow = 0;           // 실제로 들어간 유입량 (L/min). 그래프에는 이 값을 쓴다

    private int overflowGuardCount = 0;       // 넘침 방지가 유입량을 줄인 횟수
    private double overflowGuardLiters = 0.0; // 넘침 방지로 들어가지 못한 물의 총량 (L)

    // 목표에 닿았다고 보는 범위(용량 대비). ON/OFF 의 상·하한 폭(1%)보다 훨씬 엄격하게 잡았다
    // 넓게 잡으면 두 방식이 같은 시각에 "도달"해서 차이가 보이지 않는다
    private static final double REACH_TOLERANCE_RATIO = 0.001;

    // ---- 성능 지표(ControlMetrics)를 위해 계산할 때마다 쌓아 두는 값 ----
    private final double reachTolerance;        // "목표에 닿았다"고 보는 범위 = 용량의 0.1% (용량 1,000L 이면 1L)
    private double elapsedSeconds = 0.0;        // 지금까지 계산한 시간
    private double absErrorTimeSum = 0.0;       // (목표와 수위의 차이) x (시간) 의 누적. 평균 절대 오차의 분자
    private double reachSeconds = -1.0;         // 처음 목표 근처에 들어온 시각 (아직이면 -1)
    private double maxDeviation = 0.0;          // 목표 근처에 들어온 뒤의 최대 편차
    private int pumpStarts = 0;                 // 펌프를 켠 횟수
    private boolean pumpWasOn = false;          // 직전 계산에서 펌프가 켜져 있었는지
    private double totalInflowLiters = 0.0;     // 총 유입량

    public TankSimulator(double capacity, double initialLevel, double maxInflow, PumpControlStrategy strategy) {
        this.reachTolerance = capacity * REACH_TOLERANCE_RATIO;
        this.capacity = capacity;
        this.level = initialLevel;
        this.maxInflow = maxInflow;
        this.strategy = strategy;
    }

    // 시간 dtSeconds(초) 만큼 계산을 진행한다
    // outflowLpm : 이 시간 동안의 유출량 (켜져 있는 수도의 유출량 합계, L/min)
    public void step(double targetLevel, double outflowLpm, double dtSeconds) {
        if (dtSeconds <= 0) {
            throw new IllegalArgumentException("시간 간격은 0보다 커야 합니다.");
        }

        double errorBefore = targetLevel - level; // 이번 계산을 시작할 때의 오차 (도달을 "지나쳤는지" 판단하는 데 쓴다)

        // 1) 제어기가 요청한 유입량. 펌프가 낼 수 있는 범위(0 ~ 최대)로 제한한다
        double requested = clamp(strategy.calculateInflow(level, targetLevel, dtSeconds), 0.0, maxInflow);

        // 2) 넘침 방지: 이번 시간 동안 들어와도 용량을 넘지 않는 최대 유입량을 계산한다
        //    (용량까지 남은 양 / 시간) + 그 사이에 빠져나가는 양
        double roomLiters = capacity - level;
        double allowedInflow = Math.max(0.0, roomLiters * 60.0 / dtSeconds + outflowLpm);
        double actual = Math.min(requested, allowedInflow);

        if (actual < requested - 1e-9) {
            overflowGuardCount++;
            overflowGuardLiters += (requested - actual) * dtSeconds / 60.0;
        }
        strategy.onActualInflow(requested, actual);

        // 3) 수위 계산
        double newLevel = level + (actual - outflowLpm) * dtSeconds / 60.0;

        // 4) 0 ~ 용량 범위로 맞춘다. 소수점 계산 오차로 용량에 아주 조금 못 미치면 용량으로 맞춘다
        level = clamp(newLevel, 0.0, capacity);
        if (capacity - level < 1e-9) {
            level = capacity;
        }

        // 5) 성능 지표용 누적 (수위를 계산한 뒤의 값을 기준으로 한다)
        double error = targetLevel - level;
        double absError = Math.abs(error);
        elapsedSeconds += dtSeconds;
        absErrorTimeSum += absError * dtSeconds;
        totalInflowLiters += actual * dtSeconds / 60.0;

        boolean pumpOn = actual > 1e-9;
        if (pumpOn && !pumpWasOn) {
            pumpStarts++;               // 꺼져 있다가 켜졌다
        }
        pumpWasOn = pumpOn;

        // 도달 판정: 목표 ± 0.1% 안에 들어왔거나, 한 번의 계산 사이에 목표를 지나쳤다(오차의 부호가 바뀌었다)
        boolean reachedBefore = reachSeconds >= 0;
        boolean crossedTarget = errorBefore * error < 0;
        if (!reachedBefore && (absError <= reachTolerance + 1e-9 || crossedTarget)) {
            reachSeconds = elapsedSeconds;
        }
        // 최대 편차는 "도달한 다음 계산부터" 센다 (도달 판정 순간의 오차가 그대로 최대값이 되는 것을 막는다)
        if (reachedBefore) {
            maxDeviation = Math.max(maxDeviation, absError);
        }

        this.requestedInflow = requested;
        this.inflow = actual;
    }

    // 지금까지의 성능 지표
    public ControlMetrics getMetrics() {
        double meanAbsError = elapsedSeconds > 0 ? absErrorTimeSum / elapsedSeconds : 0.0;
        return new ControlMetrics(meanAbsError, reachSeconds, maxDeviation, pumpStarts, totalInflowLiters);
    }

    public double getLevel() {
        return level;
    }

    public double getInflow() {
        return inflow;
    }

    public double getRequestedInflow() {
        return requestedInflow;
    }

    public int getOverflowGuardCount() {
        return overflowGuardCount;
    }

    public double getOverflowGuardLiters() {
        return overflowGuardLiters;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}