package com.watersim.simulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// ON/OFF 제어기만 따로 확인하는 테스트 (화면도, DB도, 스프링도 필요 없다)
// 사용 예) 용량 1000L, 펌프 60 L/min, 목표 700L -> 하한 690L, 상한 710L
class OnOffControlStrategyTest {

    private static final double CAPACITY = 1000.0;
    private static final double PUMP = 60.0;
    private static final double TARGET = 700.0;

    @Test
    @DisplayName("수위가 하한 이하이면 펌프가 켜진다")
    void pumpTurnsOnAtLowerLimit() {
        OnOffControlStrategy strategy = new OnOffControlStrategy(CAPACITY, PUMP);

        assertEquals(PUMP, strategy.calculateInflow(690.0, TARGET, 1.0), 1e-9);
    }

    @Test
    @DisplayName("상한과 하한 사이에서는 이전 상태를 유지한다")
    void keepsPreviousStateBetweenLimits() {
        OnOffControlStrategy strategy = new OnOffControlStrategy(CAPACITY, PUMP);

        // 하한 이하 -> 켜짐
        assertEquals(PUMP, strategy.calculateInflow(685.0, TARGET, 1.0), 1e-9);
        // 사이(700L): 켜진 상태 유지
        assertEquals(PUMP, strategy.calculateInflow(700.0, TARGET, 1.0), 1e-9);
        // 상한 이상 -> 꺼짐
        assertEquals(0.0, strategy.calculateInflow(711.0, TARGET, 1.0), 1e-9);
        // 사이(700L): 꺼진 상태 유지
        assertEquals(0.0, strategy.calculateInflow(700.0, TARGET, 1.0), 1e-9);
        // 다시 하한 이하 -> 켜짐
        assertEquals(PUMP, strategy.calculateInflow(689.0, TARGET, 1.0), 1e-9);
    }

    @Test
    @DisplayName("목표 수위가 용량과 같아도 가득 차면 펌프가 꺼진다")
    void upperLimitNeverExceedsCapacity() {
        OnOffControlStrategy strategy = new OnOffControlStrategy(CAPACITY, PUMP);

        // 상한은 '목표+1%'(1010L)가 아니라 용량(1000L)으로 제한된다
        assertEquals(1000.0, strategy.getUpperLimit(1000.0), 1e-9);

        assertEquals(PUMP, strategy.calculateInflow(985.0, 1000.0, 1.0), 1e-9); // 하한(990L) 이하 -> 켜짐
        assertEquals(0.0, strategy.calculateInflow(1000.0, 1000.0, 1.0), 1e-9); // 가득 참 -> 꺼짐
    }

    @Test
    @DisplayName("하한은 0L 아래로 내려가지 않는다")
    void lowerLimitNeverBelowZero() {
        OnOffControlStrategy strategy = new OnOffControlStrategy(CAPACITY, PUMP);

        assertEquals(0.0, strategy.getLowerLimit(5.0), 1e-9);
    }
}