package com.watersim.dto;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

// simulation 테이블의 한 줄 (시뮬레이션 1회의 요약)
@Getter
@Setter
public class SimulationDTO {
    private Long simulationId;
    private Long tankId;
    private Long memberId;
    private String tankName;
    private String status;           // RUNNING / STOPPED / ABORTED
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private Double elapsedSec;
    private Integer capacity;
    private Integer initialLevel;
    private Integer targetLevel;
    private Double onoffFinalLevel;
    private Double pidFinalLevel;

    // 성능 지표 (종료할 때 채워진다)
    private Double onoffMae;
    private Double onoffReachSec;     // 목표에 못 닿았으면 null
    private Double onoffMaxDev;
    private Integer onoffPumpStarts;
    private Double onoffTotalInflow;
    private Double pidMae;
    private Double pidReachSec;
    private Double pidMaxDev;
    private Integer pidPumpStarts;
    private Double pidTotalInflow;

    // ---- 화면 표시용 도우미 (DB 칸이 아니라 계산해서 만드는 값) ----

    // 초를 "3분 05초" 모양의 글자로 바꾼다. 값이 없으면(null) "-"
    public static String formatSeconds(Double seconds) {
        if (seconds == null) {
            return "-";
        }
        long total = Math.round(seconds);
        long minutes = total / 60;
        long rest = total % 60;
        return minutes + "분 " + String.format("%02d", rest) + "초";
    }

    // Thymeleaf 에서 ${sim.elapsedText} 로 쓴다 (getElapsedText 를 getter 로 인식)
    public String getElapsedText() {
        return formatSeconds(elapsedSec);
    }

    // ---- 언어와 상관없는 시간 조각 (화면이 "{0}분 {1}초" / "{0}分{1}秒" 문구에 끼워 넣는다) ----
    // 값이 없으면(null) 0 을 돌려주므로, 화면에서 값이 있는지 먼저 확인하고 쓴다
    public static long minutesOf(Double seconds) {
        return seconds == null ? 0 : Math.round(seconds) / 60;
    }

    public static long restSecondsOf(Double seconds) {
        return seconds == null ? 0 : Math.round(seconds) % 60;
    }

    public long getElapsedMinutes() { return minutesOf(elapsedSec); }
    public long getElapsedRest() { return restSecondsOf(elapsedSec); }
    public long getOnoffReachMinutes() { return minutesOf(onoffReachSec); }
    public long getOnoffReachRest() { return restSecondsOf(onoffReachSec); }
    public long getPidReachMinutes() { return minutesOf(pidReachSec); }
    public long getPidReachRest() { return restSecondsOf(pidReachSec); }

    // 목표 수위에 끝내 닿지 못했으면 null 이므로, 그때는 "닿지 못함"으로 보여 준다
    public String getOnoffReachText() {
        return onoffReachSec == null ? "닿지 못함" : formatSeconds(onoffReachSec);
    }

    public String getPidReachText() {
        return pidReachSec == null ? "닿지 못함" : formatSeconds(pidReachSec);
    }
}
