package com.watersim.service;

import com.watersim.dto.OutletUsageDTO;
import com.watersim.dto.PageResult;
import com.watersim.dto.SimulationChartDTO;
import com.watersim.dto.SimulationDTO;
import com.watersim.dto.SimulationHistoryDTO;
import com.watersim.exception.ResourceNotFoundException;
import com.watersim.mapper.SimulationQueryMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 이력 조회 Service 확인 테스트 (DB 대신 메모리에 데이터를 든 가짜 Mapper 를 쓴다)
class SimulationRecordServiceTest {

    private static final long OWNER = 10L;
    private static final long OTHER = 20L;

    private final FakeQueryMapper mapper = new FakeQueryMapper();
    private final SimulationRecordService service = new SimulationRecordService(mapper);

    SimulationRecordServiceTest() {
        mapper.simulations.add(sim(1, OWNER));
        mapper.simulations.add(sim(2, OTHER));
        mapper.simulations.add(sim(3, OWNER));
        mapper.history.add(history(1, 0));
        mapper.history.add(history(1, 5));
        mapper.history.add(history(2, 0));   // 남의 이력(2번)의 기록
        mapper.events.add(event(1, "샤워"));
        mapper.events.add(event(2, "세차"));
    }

    @Test
    @DisplayName("내 이력 목록에는 내 것만 나온다")
    void listContainsOnlyMine() {
        PageResult<SimulationDTO> page = service.findPage(OWNER, 1);
        assertEquals(2, page.totalCount());
        assertEquals(2, page.items().size());
        assertTrue(page.items().stream().allMatch(s -> s.getMemberId().equals(OWNER)));
    }

    // ---------- 페이지 나누기 ----------

    // 내 이력을 25개로 늘린다 (번호 100 ~ 124, 위에서부터 이 순서로 나온다고 본다)
    private void add25() {
        mapper.simulations.removeIf(s -> s.getMemberId().equals(OWNER));
        for (long id = 100; id < 125; id++) {
            mapper.simulations.add(sim(id, OWNER));
        }
    }

    @Test
    @DisplayName("25건이면 3페이지: 10건, 10건, 5건")
    void threePages() {
        add25();

        PageResult<SimulationDTO> p1 = service.findPage(OWNER, 1);
        PageResult<SimulationDTO> p2 = service.findPage(OWNER, 2);
        PageResult<SimulationDTO> p3 = service.findPage(OWNER, 3);

        assertEquals(3, p1.totalPages());
        assertEquals(25, p1.totalCount());
        assertEquals(10, p1.items().size());
        assertEquals(10, p2.items().size());
        assertEquals(5, p3.items().size());
        assertEquals(100L, p1.items().get(0).getSimulationId());   // 1페이지 첫 줄
        assertEquals(110L, p2.items().get(0).getSimulationId());   // 2페이지는 11번째부터
        assertEquals(120L, p3.items().get(0).getSimulationId());
        assertEquals(124L, p3.items().get(4).getSimulationId());   // 마지막 줄
    }

    @Test
    @DisplayName("페이지에 따라 offset 이 (페이지-1) x 10 으로 계산된다")
    void offsetIsCalculated() {
        add25();
        service.findPage(OWNER, 3);
        assertEquals(20L, mapper.lastOffset);
        assertEquals(SimulationRecordService.PAGE_SIZE, mapper.lastLimit);
    }

    @Test
    @DisplayName("이어지는 번호의 시작값: 2페이지의 첫 줄은 11번")
    void continuingNumbers() {
        add25();
        assertEquals(0L, service.findPage(OWNER, 1).startIndex());
        assertEquals(10L, service.findPage(OWNER, 2).startIndex());
        assertEquals(20L, service.findPage(OWNER, 3).startIndex());
    }

    @Test
    @DisplayName("범위를 벗어난 페이지 번호는 가장 가까운 페이지로 맞춘다 (0, 음수 -> 1 / 너무 큰 수 -> 마지막)")
    void pageIsClamped() {
        add25();
        assertEquals(1, service.findPage(OWNER, 0).number());
        assertEquals(1, service.findPage(OWNER, -5).number());
        assertEquals(3, service.findPage(OWNER, 99).number());
        assertEquals(3, service.findPage(OWNER, Integer.MAX_VALUE).number());   // 아주 큰 수도 오류 없이 마지막 페이지
        assertEquals(20L, mapper.lastOffset);
    }

    @Test
    @DisplayName("이력이 하나도 없으면 1페이지이고 빈 목록 (목록 조회는 하지 않는다)")
    void emptyListIsPageOne() {
        mapper.simulations.removeIf(s -> s.getMemberId().equals(OWNER));
        mapper.pageQueries = 0;

        PageResult<SimulationDTO> page = service.findPage(OWNER, 4);

        assertEquals(1, page.number());
        assertEquals(0, page.totalPages());
        assertTrue(page.items().isEmpty());
        assertEquals(0, mapper.pageQueries);
    }

    @Test
    @DisplayName("정확히 10건이면 1페이지, 11건이면 2페이지")
    void boundary() {
        mapper.simulations.removeIf(s -> s.getMemberId().equals(OWNER));
        for (long id = 100; id < 110; id++) mapper.simulations.add(sim(id, OWNER));
        assertEquals(1, service.findPage(OWNER, 1).totalPages());
        mapper.simulations.add(sim(110, OWNER));
        assertEquals(2, service.findPage(OWNER, 1).totalPages());
    }

    @Test
    @DisplayName("페이지 글자 해석: 없음/빈 글자/숫자 아님/너무 큰 수는 1, 숫자는 그 값")
    void parsePage() {
        assertEquals(1, SimulationRecordService.parsePage(null));
        assertEquals(1, SimulationRecordService.parsePage(""));
        assertEquals(1, SimulationRecordService.parsePage("   "));
        assertEquals(1, SimulationRecordService.parsePage("abc"));
        assertEquals(1, SimulationRecordService.parsePage("99999999999"));
        assertEquals(1, SimulationRecordService.parsePage("2.5"));
        assertEquals(3, SimulationRecordService.parsePage("3"));
        assertEquals(3, SimulationRecordService.parsePage(" 3 "));
        assertEquals(-2, SimulationRecordService.parsePage("-2"));   // 음수는 findPage 가 1로 맞춘다
    }

    @Test
    @DisplayName("내 이력 1건 조회")
    void getMine() {
        assertEquals(3L, service.getMine(3L, OWNER).getSimulationId());
    }

    @Test
    @DisplayName("남의 이력과 없는 번호는 같은 메시지의 예외")
    void otherAndMissingLookSame() {
        ResourceNotFoundException other = assertThrows(ResourceNotFoundException.class, () -> service.getMine(2L, OWNER));
        ResourceNotFoundException missing = assertThrows(ResourceNotFoundException.class, () -> service.getMine(999L, OWNER));
        assertEquals(missing.getMessage(), other.getMessage());
    }

    @Test
    @DisplayName("그래프 데이터는 그 이력의 기록과 수도 기록만 담는다")
    void chartDataOfThatSimulation() {
        SimulationChartDTO chart = service.getChartData(1L, OWNER);
        assertEquals(2, chart.history().size());
        assertEquals(1, chart.events().size());
        assertEquals("샤워", chart.events().get(0).getOutletName());
    }

    @Test
    @DisplayName("남의 이력의 그래프 데이터는 기록을 읽기 전에 막는다")
    void chartDataOfOtherIsBlockedBeforeReading() {
        assertThrows(ResourceNotFoundException.class, () -> service.getChartData(2L, OWNER));
        assertEquals(0, mapper.historyReads);   // 기록 조회 자체가 일어나지 않았다
    }

    @Test
    @DisplayName("기록이 없는 이력(중단된 시뮬레이션 등)은 빈 목록")
    void emptyHistory() {
        SimulationChartDTO chart = service.getChartData(3L, OWNER);
        assertTrue(chart.history().isEmpty());
        assertTrue(chart.events().isEmpty());
    }

    @Test
    @DisplayName("시간 표시: 초를 '분 초' 글자로")
    void formatSeconds() {
        assertEquals("-", SimulationDTO.formatSeconds(null));
        assertEquals("0분 00초", SimulationDTO.formatSeconds(0.0));
        assertEquals("1분 21초", SimulationDTO.formatSeconds(81.0));
        assertEquals("3분 05초", SimulationDTO.formatSeconds(184.6));   // 반올림
        assertEquals("30분 00초", SimulationDTO.formatSeconds(1800.0));
    }

    @Test
    @DisplayName("목표에 닿지 못하면(null) '닿지 못함'")
    void reachText() {
        SimulationDTO s = new SimulationDTO();
        s.setOnoffReachSec(67.0);
        s.setPidReachSec(null);
        assertEquals("1분 07초", s.getOnoffReachText());
        assertEquals("닿지 못함", s.getPidReachText());
        s.setElapsedSec(125.0);
        assertEquals("2분 05초", s.getElapsedText());
    }

    // ---------- 가짜 데이터와 가짜 Mapper ----------

    private static SimulationDTO sim(long id, long memberId) {
        SimulationDTO s = new SimulationDTO();
        s.setSimulationId(id);
        s.setMemberId(memberId);
        return s;
    }

    private static SimulationHistoryDTO history(long simulationId, double sec) {
        SimulationHistoryDTO h = new SimulationHistoryDTO();
        h.setSimulationId(simulationId);
        h.setElapsedSec(sec);
        return h;
    }

    private static OutletUsageDTO event(long simulationId, String name) {
        OutletUsageDTO e = new OutletUsageDTO();
        e.setSimulationId(simulationId);
        e.setOutletName(name);
        return e;
    }

    static class FakeQueryMapper implements SimulationQueryMapper {
        final List<SimulationDTO> simulations = new ArrayList<>();
        final List<SimulationHistoryDTO> history = new ArrayList<>();
        final List<OutletUsageDTO> events = new ArrayList<>();
        int lastLimit;
        long lastOffset;
        int pageQueries;
        int historyReads;

        @Override
        public List<SimulationDTO> findPageByMemberId(Long memberId, int limit, long offset) {
            pageQueries++;
            lastLimit = limit;
            lastOffset = offset;
            List<SimulationDTO> mine = new ArrayList<>();
            for (SimulationDTO s : simulations) {
                if (s.getMemberId().equals(memberId)) {
                    mine.add(s);
                }
            }
            int from = (int) Math.min(offset, mine.size());
            int to = (int) Math.min((long) from + limit, mine.size());
            return new ArrayList<>(mine.subList(from, to));   // SQL 의 limit / offset 과 같은 동작
        }

        @Override
        public long countByMemberId(Long memberId) {
            return simulations.stream().filter(s -> s.getMemberId().equals(memberId)).count();
        }

        @Override
        public SimulationDTO findByIdAndMemberId(Long simulationId, Long memberId) {
            for (SimulationDTO s : simulations) {
                if (s.getSimulationId().equals(simulationId) && s.getMemberId().equals(memberId)) {
                    return s;
                }
            }
            return null;
        }

        @Override
        public List<SimulationHistoryDTO> findHistory(Long simulationId) {
            historyReads++;
            List<SimulationHistoryDTO> result = new ArrayList<>();
            for (SimulationHistoryDTO h : history) {
                if (h.getSimulationId().equals(simulationId)) {
                    result.add(h);
                }
            }
            return result;
        }

        @Override
        public List<OutletUsageDTO> findOutletEvents(Long simulationId) {
            List<OutletUsageDTO> result = new ArrayList<>();
            for (OutletUsageDTO e : events) {
                if (e.getSimulationId().equals(simulationId)) {
                    result.add(e);
                }
            }
            return result;
        }
    }
}