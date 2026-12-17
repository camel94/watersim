package com.watersim.dto;

import java.time.LocalDateTime;

// 관리자 화면의 "지금 실행 중인 시뮬레이션" 한 줄
//   DB 에서 읽은 값(물탱크 이름, 회원)과 메모리에서 읽은 값(경과 시간, 현재 수위)을 합친 것이다
public record AdminRunningSimulationDTO(
        long tankId,
        Long simulationId,
        String tankName,
        String userId,
        String memberName,
        LocalDateTime startedAt,
        double elapsedSeconds,
        double targetLevel,
        double onOffLevel,
        double pidLevel) {

    // 화면에 "3분 05초" 로 보여 주려고 이력 화면과 같은 변환을 쓴다
    // 화면이 선택한 언어의 "{0}분 {1}초" 문구에 끼워 넣는 시간 조각
    public long elapsedMinutes() {
        return SimulationDTO.minutesOf(elapsedSeconds);
    }

    public long elapsedRest() {
        return SimulationDTO.restSecondsOf(elapsedSeconds);
    }

    public String elapsedText() {
        return SimulationDTO.formatSeconds(elapsedSeconds);
    }
}
