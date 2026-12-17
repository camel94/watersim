package com.watersim.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// 화면(한국어/일본어)이 "{0}분 {1}초" 문구에 끼워 넣는 시간 조각이 맞는지 확인한다
class SimulationDTOTest {

    @Test
    void splitsSecondsIntoMinutesAndRest() {
        assertEquals(0, SimulationDTO.minutesOf(0.0));
        assertEquals(0, SimulationDTO.restSecondsOf(0.0));
        assertEquals(1, SimulationDTO.minutesOf(81.0));
        assertEquals(21, SimulationDTO.restSecondsOf(81.0));
        assertEquals(3, SimulationDTO.minutesOf(184.6));      // 반올림해서 185초
        assertEquals(5, SimulationDTO.restSecondsOf(184.6));
        assertEquals(30, SimulationDTO.minutesOf(1800.0));
        assertEquals(0, SimulationDTO.restSecondsOf(1800.0));
    }

    @Test
    void nullGivesZero() {
        assertEquals(0, SimulationDTO.minutesOf(null));
        assertEquals(0, SimulationDTO.restSecondsOf(null));
    }
}
