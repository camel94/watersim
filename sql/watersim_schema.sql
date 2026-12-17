-- WaterSim 데이터베이스 생성 스크립트 (MySQL 8 이상)
-- 새 DB에 처음 한 번만 실행합니다. 처음부터 끝까지 한 번에 실행하면 됩니다.
-- 샘플 계정(admin, user01~03)의 비밀번호는 모두 1234 입니다. 개발용이므로 운영 환경에서는 삭제하거나 바꾸세요.

CREATE DATABASE IF NOT EXISTS watersim DEFAULT CHARACTER SET utf8mb4;
USE watersim;

-- 1. 회원
CREATE TABLE member (
    member_id  BIGINT       PRIMARY KEY AUTO_INCREMENT,
    user_id    VARCHAR(50)  NOT NULL UNIQUE,                    -- 로그인 아이디
    password   VARCHAR(100) NOT NULL,                           -- BCrypt 암호화된 비밀번호
    name       VARCHAR(50)  NOT NULL,
    role       VARCHAR(20)  NOT NULL DEFAULT 'USER',            -- USER / ADMIN
    enabled    BOOLEAN      NOT NULL DEFAULT TRUE,              -- false = 비활성화된 회원
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. 물탱크
CREATE TABLE water_tank (
    tank_id       BIGINT       PRIMARY KEY AUTO_INCREMENT,
    member_id     BIGINT       NOT NULL,
    name          VARCHAR(50)  NOT NULL,
    capacity      INT          NOT NULL,                        -- 용량(L), 화면에서 500~2000으로 제한
    initial_level INT          NOT NULL,
    target_level  INT          NOT NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (member_id) REFERENCES member(member_id)
);

-- 3. 수도(물 사용구): 물탱크를 지우면 함께 삭제
CREATE TABLE water_outlet (
    outlet_id BIGINT      PRIMARY KEY AUTO_INCREMENT,
    tank_id   BIGINT      NOT NULL,
    name      VARCHAR(50) NOT NULL,                             -- 샤워, 설거지, 세차, 세탁기 (한국어로 저장, 화면에서 번역)
    flow_rate INT         NOT NULL,                             -- 분당 유출량(L/min)
    FOREIGN KEY (tank_id) REFERENCES water_tank(tank_id) ON DELETE CASCADE
);

-- 4. 시뮬레이션 1회의 요약 (이력 1건). 물탱크를 지워도 이력은 남도록 tank_id 는 SET NULL
CREATE TABLE simulation (
    simulation_id      BIGINT      PRIMARY KEY AUTO_INCREMENT,
    tank_id            BIGINT      NULL,
    member_id          BIGINT      NOT NULL,
    tank_name          VARCHAR(50) NOT NULL,                    -- 시작할 때 값의 복사본
    status             VARCHAR(20) NOT NULL,                    -- RUNNING / STOPPED / ABORTED
    started_at         DATETIME    NOT NULL,
    ended_at           DATETIME    NULL,
    elapsed_sec        DOUBLE      NULL,                        -- 시뮬레이션 시간(초)
    capacity           INT         NOT NULL,
    initial_level      INT         NOT NULL,
    target_level       INT         NOT NULL,
    onoff_final_level  DOUBLE      NULL,
    pid_final_level    DOUBLE      NULL,
    onoff_mae          DOUBLE      NULL COMMENT 'ON/OFF 평균 절대 오차(L)',
    onoff_reach_sec    DOUBLE      NULL COMMENT 'ON/OFF 목표 도달 시간(초). 못 닿았으면 NULL',
    onoff_max_dev      DOUBLE      NULL COMMENT 'ON/OFF 도달 후 최대 편차(L)',
    onoff_pump_starts  INT         NULL COMMENT 'ON/OFF 펌프 가동 횟수',
    onoff_total_inflow DOUBLE      NULL COMMENT 'ON/OFF 총 유입량(L)',
    pid_mae            DOUBLE      NULL COMMENT 'PID 평균 절대 오차(L)',
    pid_reach_sec      DOUBLE      NULL COMMENT 'PID 목표 도달 시간(초). 못 닿았으면 NULL',
    pid_max_dev        DOUBLE      NULL COMMENT 'PID 도달 후 최대 편차(L)',
    pid_pump_starts    INT         NULL COMMENT 'PID 펌프 가동 횟수',
    pid_total_inflow   DOUBLE      NULL COMMENT 'PID 총 유입량(L)',
    FOREIGN KEY (tank_id)   REFERENCES water_tank(tank_id) ON DELETE SET NULL,
    FOREIGN KEY (member_id) REFERENCES member(member_id),
    INDEX idx_simulation_member (member_id, started_at)
);

-- 5. 5초 간격 상태 기록 (그래프의 점들): 시뮬레이션을 지우면 함께 삭제
CREATE TABLE simulation_history (
    history_id    BIGINT  PRIMARY KEY AUTO_INCREMENT,
    simulation_id BIGINT  NOT NULL,
    elapsed_sec   DOUBLE  NOT NULL,
    target_level  DOUBLE  NOT NULL,
    onoff_level   DOUBLE  NOT NULL,
    pid_level     DOUBLE  NOT NULL,
    onoff_inflow  DOUBLE  NOT NULL,
    pid_inflow    DOUBLE  NOT NULL,
    outflow       DOUBLE  NOT NULL,
    onoff_pump_on BOOLEAN NOT NULL,
    FOREIGN KEY (simulation_id) REFERENCES simulation(simulation_id) ON DELETE CASCADE,
    INDEX idx_history_simulation (simulation_id, elapsed_sec)
);

-- 6. 수도를 켜고 끈 기록. outlet_id 는 수도가 삭제돼도 기록을 남기려고 FK 를 걸지 않음
CREATE TABLE outlet_usage_history (
    event_id      BIGINT      PRIMARY KEY AUTO_INCREMENT,
    simulation_id BIGINT      NOT NULL,
    outlet_id     BIGINT      NULL,
    outlet_name   VARCHAR(50) NOT NULL,
    action        VARCHAR(3)  NOT NULL,                         -- ON / OFF
    elapsed_sec   DOUBLE      NOT NULL,
    FOREIGN KEY (simulation_id) REFERENCES simulation(simulation_id) ON DELETE CASCADE,
    INDEX idx_outlet_usage_simulation (simulation_id, elapsed_sec)
);

-- ===== 샘플 데이터 (개발용) =====
-- 비밀번호는 모두 1234 (BCrypt)
INSERT INTO member (user_id, password, name, role, enabled) VALUES
('admin',  '$2b$12$Kzsu0XxIkVjp07.1aitLoe559GnkG7Mp4RQR3M2NQTZrb25BDkUa2', '관리자', 'ADMIN', TRUE),
('user01', '$2b$12$Kzsu0XxIkVjp07.1aitLoe559GnkG7Mp4RQR3M2NQTZrb25BDkUa2', '김민수', 'USER',  TRUE),
('user02', '$2b$12$Kzsu0XxIkVjp07.1aitLoe559GnkG7Mp4RQR3M2NQTZrb25BDkUa2', '이지은', 'USER',  TRUE),
('user03', '$2b$12$Kzsu0XxIkVjp07.1aitLoe559GnkG7Mp4RQR3M2NQTZrb25BDkUa2', '박서준', 'USER',  FALSE);

-- user01 에게만 물탱크 2개 (user02, admin 은 물탱크 없음: "내 것만 보이는지" 확인용)
INSERT INTO water_tank (member_id, name, capacity, initial_level, target_level)
SELECT member_id, '가정용 물탱크', 1000, 500, 700 FROM member WHERE user_id = 'user01';
INSERT INTO water_tank (member_id, name, capacity, initial_level, target_level)
SELECT member_id, '농장 물탱크', 2000, 800, 1400 FROM member WHERE user_id = 'user01';

-- 샘플 물탱크마다 기본 수도 4개 (새로 등록하는 물탱크는 프로그램이 자동으로 만듦)
INSERT INTO water_outlet (tank_id, name, flow_rate)
SELECT t.tank_id, o.name, o.flow_rate
FROM water_tank t
CROSS JOIN (
    SELECT '샤워' AS name, 10 AS flow_rate
    UNION ALL SELECT '설거지', 6
    UNION ALL SELECT '세차', 15
    UNION ALL SELECT '세탁기', 8
) o;

COMMIT;
