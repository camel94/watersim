package com.watersim.service;

import com.watersim.dto.AdminRunningSimulationDTO;
import com.watersim.dto.AdminSimulationRowDTO;
import com.watersim.dto.SimulationStatsDTO;
import com.watersim.mapper.AdminSimulationMapper;
import com.watersim.runtime.RunningSimulation;
import com.watersim.runtime.SimulationManager;
import com.watersim.simulation.OutletSpec;
import com.watersim.simulation.SimulationEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 관리자 시뮬레이션 Service 확인 테스트 (가짜 시계, 가짜 Mapper)
class AdminSimulationServiceTest {

    private final AtomicLong clock = new AtomicLong(0);
    private final SimulationManager manager = new SimulationManager(clock::get);
    private final FakeAdminMapper adminMapper = new FakeAdminMapper();
    private final StubSimulationService simulationService = new StubSimulationService(manager);
    private final AdminSimulationService service = new AdminSimulationService(manager, adminMapper, simulationService);

    private RunningSimulation startSimulation(long tankId, long memberId, Long simulationId) {
        RunningSimulation s = manager.start(tankId, memberId,
                new SimulationEngine(1000, 500, 700, List.of(new OutletSpec(1, "샤워", 10))));
        s.setSimulationId(simulationId);
        return s;
    }

    private static AdminSimulationRowDTO row(long simulationId, String tankName, String userId, String memberName) {
        AdminSimulationRowDTO r = new AdminSimulationRowDTO();
        r.setSimulationId(simulationId);
        r.setTankName(tankName);
        r.setUserId(userId);
        r.setMemberName(memberName);
        return r;
    }

    @Test
    @DisplayName("실행 중 목록: 메모리의 실행 상태와 DB 의 이름/회원 정보를 합친다")
    void runningListMergesMemoryAndDb() {
        startSimulation(1, 10, 100L);
        adminMapper.rows.put(100L, row(100, "가정용", "user01", "홍길동"));
        clock.addAndGet(5_000_000_000L);
        manager.tickAll();

        List<AdminRunningSimulationDTO> list = service.findRunning();

        assertEquals(1, list.size());
        AdminRunningSimulationDTO r = list.get(0);
        assertEquals(1L, r.tankId());
        assertEquals("가정용", r.tankName());
        assertEquals("user01", r.userId());
        assertEquals(700.0, r.targetLevel(), 1e-9);
        assertEquals(5.0, r.elapsedSeconds(), 1e-9);
        assertEquals("0분 05초", r.elapsedText());
    }

    @Test
    @DisplayName("실행 중인 것이 없으면 DB 를 조회하지 않는다 (빈 in () 은 SQL 오류)")
    void noQueryWhenNothingRunning() {
        assertTrue(service.findRunning().isEmpty());
        assertEquals(0, adminMapper.findCalls);
    }

    @Test
    @DisplayName("DB 에만 RUNNING 으로 남은 오래된 행은 목록에 나오지 않는다 (실행 여부의 기준은 메모리)")
    void staleDbRowsAreNotListed() {
        adminMapper.rows.put(500L, row(500, "오래된", "old", "옛날"));   // 메모리에는 없다
        startSimulation(1, 10, 100L);
        adminMapper.rows.put(100L, row(100, "가정용", "user01", "홍길동"));

        List<AdminRunningSimulationDTO> list = service.findRunning();

        assertEquals(1, list.size());
        assertEquals(100L, list.get(0).simulationId());
        assertEquals(List.of(100L), adminMapper.lastIds);   // 메모리에 있는 번호만 물어봤다
    }

    @Test
    @DisplayName("DB 에 행이 없는 실행 중 시뮬레이션은 오류 없이 건너뛴다")
    void skipWhenDbRowMissing() {
        startSimulation(1, 10, 999L);          // DB 에 이 번호의 행이 없다
        startSimulation(2, 20, 100L);
        adminMapper.rows.put(100L, row(100, "가정용", "user01", "홍길동"));

        List<AdminRunningSimulationDTO> list = service.findRunning();

        assertEquals(1, list.size());
        assertEquals(100L, list.get(0).simulationId());
    }

    @Test
    @DisplayName("이력 저장 전이라 번호가 없는 시뮬레이션은 건너뛴다")
    void skipWithoutSimulationId() {
        startSimulation(1, 10, null);
        assertTrue(service.findRunning().isEmpty());
    }

    @Test
    @DisplayName("먼저 시작한 것이 위에 나온다")
    void sortedByStartTime() throws Exception {
        startSimulation(1, 10, 100L);
        Thread.sleep(5);                       // 시작 시각(실제 시계)이 달라지도록 잠깐 기다린다
        startSimulation(2, 20, 101L);
        adminMapper.rows.put(100L, row(100, "A", "u1", "n1"));
        adminMapper.rows.put(101L, row(101, "B", "u2", "n2"));

        List<AdminRunningSimulationDTO> list = service.findRunning();

        assertEquals("A", list.get(0).tankName());
        assertEquals("B", list.get(1).tankName());
    }

    @Test
    @DisplayName("통계: DB 집계에 지금 실행 중인 개수(메모리)를 채워 준다")
    void statsHasRunningCount() {
        adminMapper.stats.setTotalCount(7);
        startSimulation(1, 10, 100L);
        startSimulation(2, 20, 101L);

        SimulationStatsDTO stats = service.getStats();

        assertEquals(7, stats.getTotalCount());
        assertEquals(2, stats.getRunningCount());
    }

    @Test
    @DisplayName("강제 종료는 SimulationService 에게 맡기고, 예외는 그대로 전달한다")
    void forceStopDelegates() {
        service.forceStop(3L);
        assertEquals(List.of(3L), simulationService.forceStopped);

        simulationService.failWith = new IllegalStateException("실행 중인 시뮬레이션이 없습니다.");
        assertThrows(IllegalStateException.class, () -> service.forceStop(4L));
    }

    // ---------- 가짜들 ----------

    static class FakeAdminMapper implements AdminSimulationMapper {
        final Map<Long, AdminSimulationRowDTO> rows = new HashMap<>();
        final SimulationStatsDTO stats = new SimulationStatsDTO();
        int findCalls;
        List<Long> lastIds;

        @Override
        public List<AdminSimulationRowDTO> findRowsByIds(List<Long> ids) {
            findCalls++;
            lastIds = ids;
            List<AdminSimulationRowDTO> result = new ArrayList<>();
            for (AdminSimulationRowDTO r : rows.values()) {
                if (ids.contains(r.getSimulationId())) {
                    result.add(r);
                }
            }
            return result;
        }

        @Override
        public SimulationStatsDTO selectStats() {
            return stats;
        }
    }

    static class StubSimulationService extends SimulationService {
        final List<Long> forceStopped = new ArrayList<>();
        RuntimeException failWith;

        StubSimulationService(SimulationManager manager) {
            super(null, manager, null, null);
        }

        @Override
        public void forceStop(Long tankId) {
            if (failWith != null) {
                throw failWith;
            }
            forceStopped.add(tankId);
        }
    }
}