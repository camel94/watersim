package com.watersim.simulation;

// PID 제어
//   오차 = 목표 수위 - 현재 수위
//   P (비례) : 오차에 비례해서 유입량을 정한다. 오차가 클수록 많이 넣는다
//   I (적분) : 오차가 쌓인 양만큼 보정한다. 수도에서 계속 빠져나가는 양을 채워서 오차를 0으로 만든다
//   D (미분) : 수위가 빨리 변할수록 출력을 줄인다. 목표를 넘어가는 것(오버슈트)을 막는다
//   출력 = Kp*오차 + (적분항) - Kd*(수위 변화 속도)
//
// 두 가지 안전장치가 들어 있다
//   1) 적분 폭주 방지(anti-windup) : 출력이 한계(0 또는 최대)에 걸려 있는 동안에는 적분을 더 쌓지 않는다.
//      안 그러면 시작할 때 오차가 커서 적분이 엄청 쌓이고, 목표를 크게 넘어간 뒤에야 풀린다
//   2) 미분은 "오차"가 아니라 "수위 변화"에 적용한다. 목표 수위를 갑자기 바꿔도 출력이 튀지 않는다
public class PidControlStrategy implements PumpControlStrategy {

    private final double kp;
    private final double ki;
    private final double kd;
    private final double maxFlow; // 출력의 최댓값 (펌프 최대 유량)

    private double integral = 0.0;             // 적분항 (L/min 단위). 0 ~ maxFlow 범위로 제한
    private double previousLevel;              // 직전 계산의 수위 (수위 변화 속도 계산용)
    private double previousDt;                 // 직전 계산의 시간 간격(초). 직전 수위 -> 현재 수위로 변하는 데 걸린 시간이다
    private boolean hasPrevious = false;       // previousLevel 이 있는지 (첫 계산에서는 없다)
    private double lastIntegralIncrement = 0.0; // 직전 계산에서 적분에 더한 양 (되돌리기용)

    public PidControlStrategy(double maxFlow) {
        this(SimulationConstants.PID_KP, SimulationConstants.PID_KI, SimulationConstants.PID_KD, maxFlow);
    }

    public PidControlStrategy(double kp, double ki, double kd, double maxFlow) {
        this.kp = kp;
        this.ki = ki;
        this.kd = kd;
        this.maxFlow = maxFlow;
    }

    @Override
    public double calculateInflow(double currentLevel, double targetLevel, double dtSeconds) {
        double error = targetLevel - currentLevel;

        // 수위가 1초에 몇 L 변하는지 (오르는 중이면 +, 내리는 중이면 -). 첫 계산에서는 0
        // 나누는 시간은 "이번 dt"가 아니라 "직전 dt"이다.
        //   직전 수위 -> 현재 수위로 바뀌는 데 걸린 시간이 직전 계산의 dt 이기 때문이다.
        //   이번 dt 로 나누면, 계산 간격이 1초 -> 0.01초처럼 들쭉날쭉할 때 속도가 100배로 튀어서
        //   PID 출력이 0 과 최대값 사이를 오락가락하게 된다 (실제 스케줄러에서 나타난 문제)
        double levelSpeed = (hasPrevious && previousDt > 0)
                ? (currentLevel - previousLevel) / previousDt : 0.0;
        previousLevel = currentLevel;
        previousDt = dtSeconds;   // 다음 계산에서 쓸 "이번 수위 -> 다음 수위" 구간의 시간
        hasPrevious = true;

        // 적분: 오차 x 시간 을 쌓는다. 단, 0 ~ maxFlow 범위를 벗어나지 않게 한다
        double newIntegral = clamp(integral + ki * error * dtSeconds, 0.0, maxFlow);

        // 아직 한계로 자르기 전의 출력
        double rawOutput = kp * error + newIntegral - kd * levelSpeed;

        // 안전장치 1) 출력이 한계에 걸렸고 오차가 계속 그 방향으로 밀고 있으면 적분을 쌓지 않는다
        boolean pushingFurtherIntoLimit =
                (rawOutput > maxFlow && error > 0) || (rawOutput < 0 && error < 0);
        if (pushingFurtherIntoLimit) {
            lastIntegralIncrement = 0.0;
        } else {
            lastIntegralIncrement = newIntegral - integral;
            integral = newIntegral;
        }

        // 최종 출력은 펌프가 낼 수 있는 범위(0 ~ 최대)로 자른다
        return clamp(rawOutput, 0.0, maxFlow);
    }

    // 물탱크가 넘칠 것 같아서 시뮬레이터가 유입량을 줄였다면, 이번에 쌓은 적분을 취소한다
    // ("들어가지 않은 물"을 기준으로 계속 보정하면 적분이 엉뚱하게 커지기 때문)
    @Override
    public void onActualInflow(double requestedInflow, double actualInflow) {
        if (actualInflow < requestedInflow - 1e-9 && lastIntegralIncrement > 0) {
            integral = clamp(integral - lastIntegralIncrement, 0.0, maxFlow);
            lastIntegralIncrement = 0.0;
        }
    }

    // 현재 적분항 (테스트와 확인용)
    public double getIntegral() {
        return integral;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}