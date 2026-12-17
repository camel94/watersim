package com.watersim.service;

import com.watersim.dto.MemberDTO;
import com.watersim.dto.OutletUsageDTO;
import com.watersim.dto.SimulationChartDTO;
import com.watersim.dto.SimulationDTO;
import com.watersim.dto.SimulationHistoryDTO;
import com.watersim.dto.SimulationStateDTO;
import com.watersim.dto.WaterOutletDTO;
import com.watersim.dto.WaterTankDTO;
import com.watersim.exception.ResourceNotFoundException;
import com.watersim.mapper.MemberMapper;
import com.watersim.mapper.OutletUsageMapper;
import com.watersim.mapper.SimulationHistoryMapper;
import com.watersim.mapper.SimulationMapper;
import com.watersim.mapper.WaterOutletMapper;
import com.watersim.mapper.WaterTankMapper;
import com.watersim.runtime.SimulationManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// SimulationService 확인 테스트
// DB 대신 "가짜 Mapper"(메모리에 데이터를 들고 있는 클래스)를 넣고, 시계도 가짜 시계를 써서
// DB 없이 "누가 무엇을 할 수 있는가"를 확인한다
class SimulationServiceTest {

    private static final long OWNER = 10L;   // 1번 물탱크의 주인
    private static final long OTHER = 20L;   // 2번 물탱크의 주인

    private final AtomicLong clock = new AtomicLong(0);
    private final SimulationManager manager = new SimulationManager(clock::get);
    private final FakeTankMapper tankMapper = new FakeTankMapper();
    private final FakeOutletMapper outletMapper = new FakeOutletMapper(tankMapper);
    private final FakeSimulationMapper simulationMapper = new FakeSimulationMapper();
    private final FakeHistoryMapper historyMapper = new FakeHistoryMapper();
    private final FakeOutletUsageMapper outletUsageMapper = new FakeOutletUsageMapper();
    private final SimulationHistoryService historyService =
            new SimulationHistoryService(simulationMapper, historyMapper, outletUsageMapper);
    private final FakeMemberMapper memberMapper = new FakeMemberMapper();
    private final WaterTankService tankService = new WaterTankService(tankMapper, outletMapper, manager);
    private final SimulationService service =
            new SimulationService(tankService, manager, historyService, memberMapper);

    // JUnit 은 테스트 메서드마다 이 클래스의 새 객체를 만들기 때문에, 생성자에서 준비한 데이터는 테스트마다 새로 만들어진다
    SimulationServiceTest() {
        addTank(1, OWNER, 1000, 500, 700, 1); // 수도 번호 1 ~ 4
        addTank(2, OTHER, 1000, 500, 700, 5); // 수도 번호 5 ~ 8
        memberMapper.enabled.put(OWNER, true);
        memberMapper.enabled.put(OTHER, true);
    }

    private void advanceSeconds(double seconds) {
        clock.addAndGet((long) (seconds * 1_000_000_000L));
    }

    @Test
    @DisplayName("주인이 시작하면 DB 의 물탱크 설정으로 시뮬레이션이 시작된다")
    void startUsesTankSettingsFromDb() {
        SimulationStateDTO state = service.start(1L, OWNER);

        assertTrue(state.running());
        assertEquals(1, (int) state.tankId());
        assertEquals(1000.0, state.capacity(), 1e-9);
        assertEquals(700.0, state.targetLevel(), 1e-9);
        assertEquals(500.0, state.onOff().level(), 1e-9);
        assertEquals(500.0, state.pid().level(), 1e-9);
        assertEquals(4, state.outlets().size());
        assertEquals(0.0, state.outflowLpm(), 1e-9);
        assertTrue(manager.isRunning(1));
    }

    @Test
    @DisplayName("허용된 배속으로 시작하면 상태에 배속이 담긴다")
    void startWithSpeed() {
        SimulationStateDTO state = service.start(1L, OWNER, 10);

        assertTrue(state.running());
        assertEquals(10, state.speed());
        assertEquals(10, manager.find(1).get().getSpeed());
    }

    @Test
    @DisplayName("허용되지 않은 배속은 거부하고 시작하지 않는다")
    void invalidSpeedIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.start(1L, OWNER, 7));
        assertThrows(IllegalArgumentException.class, () -> service.start(1L, OWNER, 0));
        assertFalse(manager.isRunning(1));
    }

    @Test
    @DisplayName("배속을 정하지 않고 시작하면 1배속이다")
    void startWithoutSpeedIsNormal() {
        assertEquals(1, service.start(1L, OWNER).speed());
    }

    @Test
    @DisplayName("남의 물탱크는 시작할 수 없다 (404)")
    void otherMemberCannotStart() {
        assertThrows(ResourceNotFoundException.class, () -> service.start(1L, OTHER));
        assertFalse(manager.isRunning(1));
    }

    @Test
    @DisplayName("이미 실행 중인 물탱크를 다시 시작하면 예외가 발생한다 (409)")
    void duplicateStartThrows() {
        service.start(1L, OWNER);

        assertThrows(IllegalStateException.class, () -> service.start(1L, OWNER));
    }

    @Test
    @DisplayName("수도를 켜고 끄면 총 유출량이 바뀐다")
    void setOutletChangesOutflow() {
        service.start(1L, OWNER);

        assertEquals(10.0, service.setOutlet(1L, 1L, true, OWNER).outflowLpm(), 1e-9);  // 샤워 10
        assertEquals(16.0, service.setOutlet(1L, 2L, true, OWNER).outflowLpm(), 1e-9);  // + 설거지 6
        SimulationStateDTO state = service.setOutlet(1L, 1L, false, OWNER);             // 샤워 끔
        assertEquals(6.0, state.outflowLpm(), 1e-9);
        assertFalse(state.outlets().get(0).on());
        assertTrue(state.outlets().get(1).on());
    }

    @Test
    @DisplayName("수도 조작이 거부되는 경우: 없는 수도, 남의 수도, 남의 물탱크, 실행 중이 아님")
    void setOutletRejections() {
        service.start(1L, OWNER);

        // 없는 수도 번호, 그리고 2번 물탱크(남의 것)에 속한 수도 번호는 1번 물탱크의 엔진이 모른다
        assertThrows(IllegalArgumentException.class, () -> service.setOutlet(1L, 99L, true, OWNER));
        assertThrows(IllegalArgumentException.class, () -> service.setOutlet(1L, 5L, true, OWNER));
        // 남의 물탱크 (실행 중이든 아니든 404)
        assertThrows(ResourceNotFoundException.class, () -> service.setOutlet(1L, 1L, true, OTHER));
        assertThrows(ResourceNotFoundException.class, () -> service.setOutlet(2L, 5L, true, OWNER));
        // 내 물탱크이지만 실행 중이 아님 (409)
        assertThrows(IllegalStateException.class, () -> service.setOutlet(2L, 5L, true, OTHER));
    }

    @Test
    @DisplayName("목표 수위를 바꿀 수 있고, 범위를 벗어나면 거부되며 기존 값이 유지된다")
    void changeTarget() {
        service.start(1L, OWNER);

        SimulationStateDTO changed = service.changeTarget(1L, 800, OWNER);
        assertEquals(800.0, changed.targetLevel(), 1e-9);
        assertEquals(790.0, changed.onOff().lowerLimit(), 1e-9); // 상·하한도 새 목표를 따라간다
        assertEquals(810.0, changed.onOff().upperLimit(), 1e-9);

        assertThrows(IllegalArgumentException.class, () -> service.changeTarget(1L, 1001, OWNER)); // 용량 초과
        assertThrows(IllegalArgumentException.class, () -> service.changeTarget(1L, -1, OWNER));
        assertEquals(800.0, service.getState(1L, OWNER).targetLevel(), 1e-9);
    }

    @Test
    @DisplayName("종료하면 최종 상태를 돌려주고, 수도는 모두 꺼지고, 다시 종료할 수 없다")
    void stopReturnsFinalState() {
        service.start(1L, OWNER);
        service.setOutlet(1L, 1L, true, OWNER);
        advanceSeconds(5);

        SimulationStateDTO finalState = service.stop(1L, OWNER);

        assertFalse(finalState.running());
        assertEquals(5.0, finalState.elapsedSeconds(), 1e-6);
        assertEquals(0.0, finalState.outflowLpm(), 1e-9);
        for (SimulationStateDTO.OutletView outlet : finalState.outlets()) {
            assertFalse(outlet.on());
        }
        assertFalse(manager.isRunning(1));
        assertThrows(IllegalStateException.class, () -> service.stop(1L, OWNER));
    }

    @Test
    @DisplayName("다른 사람은 내 시뮬레이션을 조회, 조작, 종료할 수 없고 내 시뮬레이션은 그대로 유지된다")
    void otherMemberCannotTouchMySimulation() {
        service.start(1L, OWNER);

        assertThrows(ResourceNotFoundException.class, () -> service.getState(1L, OTHER));
        assertThrows(ResourceNotFoundException.class, () -> service.setOutlet(1L, 1L, true, OTHER));
        assertThrows(ResourceNotFoundException.class, () -> service.changeTarget(1L, 900, OTHER));
        assertThrows(ResourceNotFoundException.class, () -> service.stop(1L, OTHER));

        // 시도가 모두 막혔으므로 아무것도 바뀌지 않았다
        assertTrue(manager.isRunning(1));
        SimulationStateDTO state = service.getState(1L, OWNER);
        assertEquals(0.0, state.outflowLpm(), 1e-9);
        assertEquals(700.0, state.targetLevel(), 1e-9);
    }

    @Test
    @DisplayName("시작 전에는 DB 설정 그대로의 '시작 전 상태'를 보여 준다")
    void stateBeforeStart() {
        SimulationStateDTO state = service.getState(1L, OWNER);

        assertFalse(state.running());
        assertEquals(0.0, state.elapsedSeconds(), 1e-9);
        assertEquals(500.0, state.onOff().level(), 1e-9);
        assertEquals(700.0, state.targetLevel(), 1e-9);
        assertEquals(4, state.outlets().size());
        assertThrows(ResourceNotFoundException.class, () -> service.getState(1L, OTHER));
    }

    @Test
    @DisplayName("실행 중에 상태를 반복 조회해도 DB 는 조회하지 않는다")
    void pollingWhileRunningDoesNotQueryDb() {
        service.start(1L, OWNER);
        int callsAfterStart = tankMapper.findByIdCalls;

        for (int i = 0; i < 5; i++) {
            service.getState(1L, OWNER);
        }

        assertEquals(callsAfterStart, tankMapper.findByIdCalls); // 메모리에 적어 둔 주인 정보로만 확인했다
    }

    @Test
    @DisplayName("서로 다른 사용자의 시뮬레이션은 독립적으로 계산된다")
    void differentMembersRunIndependently() {
        service.start(1L, OWNER);
        service.start(2L, OTHER);
        service.setOutlet(1L, 1L, true, OWNER); // 1번 물탱크에만 샤워(10 L/min)를 켠다

        advanceSeconds(1);
        manager.tickAll();

        assertEquals(500.83, service.getState(1L, OWNER).onOff().level(), 1e-9); // 500 + (60 - 10) / 60
        assertEquals(501.0, service.getState(2L, OTHER).onOff().level(), 1e-9);  // 500 + 60 / 60
        assertEquals(0.0, service.getState(2L, OTHER).outflowLpm(), 1e-9);
    }

    // ---------- 이력 저장 (5-4) ----------

    @Test
    @DisplayName("시작하면 물탱크 설정을 복사한 '실행 중' 기록이 DB 에 저장된다")
    void startSavesRunningRow() {
        service.start(1L, OWNER);

        assertEquals(1, simulationMapper.rows.size());
        SimulationDTO row = simulationMapper.rows.get(0);
        assertEquals("RUNNING", row.getStatus());
        assertEquals(OWNER, (long) row.getMemberId());
        assertEquals(1, (int) (long) row.getTankId());
        assertEquals("테스트 물탱크 1", row.getTankName());
        assertEquals(1000, (int) row.getCapacity());
        assertEquals(500, (int) row.getInitialLevel());
        assertEquals(700, (int) row.getTargetLevel());
        assertTrue(row.getStartedAt() != null);
        assertTrue(row.getEndedAt() == null);
        // 메모리의 실행 중인 시뮬레이션이 DB 기록의 번호를 알고 있다
        assertEquals(row.getSimulationId(), manager.find(1).get().getSimulationId());
    }

    @Test
    @DisplayName("시작 기록을 저장하지 못하면 시작하지 않은 것으로 되돌린다")
    void startIsRolledBackWhenRecordFails() {
        simulationMapper.failOnInsert = true;

        assertThrows(IllegalStateException.class, () -> service.start(1L, OWNER));

        assertFalse(manager.isRunning(1));
    }

    @Test
    @DisplayName("종료하면 결과와 상태 기록, 수도 기록이 DB 에 저장된다")
    void stopSavesResultAndRecords() {
        service.start(1L, OWNER);
        advanceSeconds(4);
        service.setOutlet(1L, 1L, true, OWNER);   // 4초에 샤워를 켠다
        advanceSeconds(3);                          // 7초에 종료

        SimulationStateDTO finalState = service.stop(1L, OWNER);

        SimulationDTO row = simulationMapper.rows.get(0);
        assertEquals("STOPPED", row.getStatus());
        assertTrue(row.getEndedAt() != null);
        assertEquals(7.0, row.getElapsedSec(), 1e-6);
        assertEquals(finalState.onOff().level(), row.getOnoffFinalLevel(), 0.01);
        assertEquals(finalState.pid().level(), row.getPidFinalLevel(), 0.01);

        // 상태 기록: 0초(시작)와 7초(종료)
        assertEquals(2, historyMapper.rows.size());
        assertEquals(0.0, historyMapper.rows.get(0).getElapsedSec(), 1e-9);
        assertEquals(7.0, historyMapper.rows.get(1).getElapsedSec(), 1e-6);
        assertEquals(row.getSimulationId(), historyMapper.lastSimulationId);

        // 수도 기록: 4초 ON, 종료할 때 켜져 있던 수도의 OFF
        assertEquals(2, outletUsageMapper.rows.size());
        assertEquals("ON", outletUsageMapper.rows.get(0).getAction());
        assertEquals(4.0, outletUsageMapper.rows.get(0).getElapsedSec(), 1e-6);
        assertEquals("샤워", outletUsageMapper.rows.get(0).getOutletName());
        assertEquals("OFF", outletUsageMapper.rows.get(1).getAction());
        assertEquals(7.0, outletUsageMapper.rows.get(1).getElapsedSec(), 1e-6);
    }

    @Test
    @DisplayName("이미 켜진 수도를 또 켜라고 해도 기록은 늘지 않는다")
    void outletEventsAreRecordedOnlyWhenStateChanges() {
        service.start(1L, OWNER);

        service.setOutlet(1L, 1L, true, OWNER);   // OFF -> ON : 기록
        service.setOutlet(1L, 1L, true, OWNER);   // ON -> ON  : 기록 안 함
        service.setOutlet(1L, 1L, false, OWNER);  // ON -> OFF : 기록
        service.stop(1L, OWNER);                   // 종료 때 켜져 있는 수도가 없으니 추가 기록 없음

        assertEquals(2, outletUsageMapper.rows.size());
        assertEquals("ON", outletUsageMapper.rows.get(0).getAction());
        assertEquals("OFF", outletUsageMapper.rows.get(1).getAction());
    }

    @Test
    @DisplayName("저장에 실패해도 메모리의 시뮬레이션은 이미 종료되어 있고, 서버를 다시 켜면 ABORTED 로 정리된다")
    void saveFailureStillStopsAndIsCleanedUpLater() {
        service.start(1L, OWNER);
        simulationMapper.failOnFinish = true;

        assertThrows(IllegalStateException.class, () -> service.stop(1L, OWNER));

        assertFalse(manager.isRunning(1));                                   // 계산은 이미 멈췄다
        assertEquals("RUNNING", simulationMapper.rows.get(0).getStatus());   // DB 에는 실행 중으로 남아 있다
        assertEquals(1, historyService.abortUnfinished());                   // 서버를 다시 켤 때의 정리
        assertEquals("ABORTED", simulationMapper.rows.get(0).getStatus());
        assertTrue(simulationMapper.rows.get(0).getEndedAt() != null);
    }

    @Test
    @DisplayName("서버 시작 때의 정리는 실행 중이던 기록만 ABORTED 로 바꾸고, 정상 종료된 기록은 건드리지 않는다")
    void abortUnfinishedOnlyTouchesRunningRows() {
        service.start(1L, OWNER);
        service.stop(1L, OWNER);          // 정상 종료 (STOPPED)
        service.start(2L, OTHER);         // 종료하지 않음 (RUNNING)

        assertEquals(1, historyService.abortUnfinished());

        assertEquals("STOPPED", simulationMapper.rows.get(0).getStatus());
        assertEquals("ABORTED", simulationMapper.rows.get(1).getStatus());
    }

    @Test
    @DisplayName("상태 조회에 성능 지표가 들어 있고, 도달 전에는 도달 시간이 null 이다")
    void stateContainsMetrics() {
        service.start(1L, OWNER);
        for (int i = 0; i < 20; i++) {
            advanceSeconds(1);
            manager.tickAll();
        }

        SimulationStateDTO state = service.getState(1L, OWNER);

        assertEquals(1, state.onOff().metrics().pumpStarts());            // 처음 한 번 켜졌다
        assertEquals(20.0, state.onOff().metrics().totalInflowLiters(), 0.01); // 60 L/min x 20초
        assertTrue(state.onOff().metrics().reachSeconds() == null);        // 아직 목표(700L) 근처가 아니다
        assertTrue(state.pid().metrics().meanAbsError() > 150.0);
    }

    @Test
    @DisplayName("종료하면 두 방식의 성능 지표가 요약 기록에 저장된다")
    void stopSavesMetrics() {
        service.start(1L, OWNER);
        for (int i = 0; i < 20; i++) {
            advanceSeconds(1);
            manager.tickAll();
        }

        service.stop(1L, OWNER);

        SimulationDTO row = simulationMapper.rows.get(0);
        assertEquals(20.0, row.getOnoffTotalInflow(), 0.01);
        assertEquals(20.0, row.getPidTotalInflow(), 0.01);
        assertEquals(1, (int) row.getOnoffPumpStarts());
        assertEquals(1, (int) row.getPidPumpStarts());
        assertTrue(row.getOnoffMae() > 150.0 && row.getPidMae() > 150.0);
        assertTrue(row.getOnoffReachSec() == null && row.getPidReachSec() == null, "도달 전이라 null 로 저장된다");
    }

    // ---------- 데이터 준비 도우미 ----------

    private void addTank(long tankId, long memberId, int capacity, int initial, int target, long firstOutletId) {
        WaterTankDTO tank = new WaterTankDTO();
        tank.setTankId(tankId);
        tank.setMemberId(memberId);
        tank.setName("테스트 물탱크 " + tankId);
        tank.setCapacity(capacity);
        tank.setInitialLevel(initial);
        tank.setTargetLevel(target);
        tankMapper.tanks.add(tank);

        String[] names = {"샤워", "설거지", "세차", "세탁기"};
        int[] flows = {10, 6, 15, 8};
        for (int i = 0; i < 4; i++) {
            WaterOutletDTO outlet = new WaterOutletDTO();
            outlet.setOutletId(firstOutletId + i);
            outlet.setTankId(tankId);
            outlet.setName(names[i]);
            outlet.setFlowRate(flows[i]);
            outletMapper.outlets.add(outlet);
        }
    }

    // ---------- 가짜 Mapper (DB 대신 메모리의 목록을 사용) ----------

    @Test
    @DisplayName("실행 중 그래프 기록: 시작 직후 0초 기록이 있고, 시간이 지나면 5초 간격으로 늘어난다")
    void liveChartGrowsEveryFiveSeconds() {
        service.start(1L, OWNER);
        assertEquals(1, service.getLiveChart(1L, OWNER).history().size());   // 0초

        for (int i = 0; i < 12; i++) {   // 실제 스케줄러처럼 1초마다 계산한다
            advanceSeconds(1);
            manager.tickAll();
        }
        SimulationChartDTO chart = service.getLiveChart(1L, OWNER);
        assertEquals(3, chart.history().size());                              // 0, 5, 10 초
        assertEquals(5.0, chart.history().get(1).getElapsedSec(), 1e-9);
        assertEquals(700.0, chart.history().get(1).getTargetLevel(), 1e-9);
    }

    @Test
    @DisplayName("실행 중 그래프 기록에 수도 켜기/끄기가 ON/OFF 글자로 들어간다")
    void liveChartHasOutletEvents() {
        service.start(1L, OWNER);
        advanceSeconds(3);
        service.setOutlet(1L, 1L, true, OWNER);
        advanceSeconds(4);
        service.setOutlet(1L, 1L, false, OWNER);

        SimulationChartDTO chart = service.getLiveChart(1L, OWNER);
        assertEquals(2, chart.events().size());
        assertEquals("ON", chart.events().get(0).getAction());
        assertEquals("OFF", chart.events().get(1).getAction());
        assertEquals("샤워", chart.events().get(0).getOutletName());
    }

    @Test
    @DisplayName("실행 중이 아니면 빈 기록 (내 물탱크일 때)")
    void liveChartEmptyWhenNotRunning() {
        SimulationChartDTO chart = service.getLiveChart(1L, OWNER);
        assertTrue(chart.history().isEmpty());
        assertTrue(chart.events().isEmpty());
    }

    @Test
    @DisplayName("남의 물탱크의 그래프 기록은 볼 수 없다 (실행 중이든 아니든 404)")
    void liveChartOfOtherIsBlocked() {
        assertThrows(ResourceNotFoundException.class, () -> service.getLiveChart(1L, OTHER)); // 실행 중 아님
        service.start(1L, OWNER);
        assertThrows(ResourceNotFoundException.class, () -> service.getLiveChart(1L, OTHER)); // 실행 중
        assertThrows(ResourceNotFoundException.class, () -> service.getLiveChart(999L, OWNER)); // 없는 번호
    }


    // ---------- 5-6a: 실행 중 수정/삭제 금지, 비활성화 회원 ----------

    @Test
    @DisplayName("실행 중인 물탱크는 수정할 수 없다 (409 에 해당하는 IllegalStateException)")
    void cannotUpdateWhileRunning() {
        service.start(1L, OWNER);
        assertThrows(IllegalStateException.class, () -> tankService.update(1L, OWNER, formOf("새 이름")));
        assertEquals(0, tankMapper.updateCalls);   // DB 수정까지 가지도 않았다
    }

    @Test
    @DisplayName("실행 중인 물탱크는 삭제할 수 없다")
    void cannotDeleteWhileRunning() {
        service.start(1L, OWNER);
        assertThrows(IllegalStateException.class, () -> tankService.delete(1L, OWNER));
        assertEquals(0, tankMapper.deleteCalls);
    }

    @Test
    @DisplayName("종료하면 다시 수정/삭제할 수 있다")
    void canEditAfterStop() {
        service.start(1L, OWNER);
        service.stop(1L, OWNER);
        tankService.update(1L, OWNER, formOf("새 이름"));
        tankService.delete(1L, OWNER);
        assertEquals(1, tankMapper.updateCalls);
        assertEquals(1, tankMapper.deleteCalls);
    }

    @Test
    @DisplayName("남의 물탱크는 실행 중이어도 '실행 중' 메시지가 아니라 404 로 막는다 (실행 여부를 알려 주지 않는다)")
    void otherMemberGetsNotFoundNotRunningMessage() {
        service.start(1L, OWNER);
        assertThrows(ResourceNotFoundException.class, () -> tankService.update(1L, OTHER, formOf("x")));
        assertThrows(ResourceNotFoundException.class, () -> tankService.delete(1L, OTHER));
    }

    @Test
    @DisplayName("비활성화된 회원은 시작할 수 없다")
    void disabledMemberCannotStart() {
        memberMapper.enabled.put(OWNER, false);
        assertThrows(IllegalStateException.class, () -> service.start(1L, OWNER));
        assertFalse(manager.isRunning(1));
        assertEquals(0, simulationMapper.rows.size());   // 이력도 남지 않았다
    }

    @Test
    @DisplayName("회원의 실행 중 시뮬레이션을 모두 종료하고 이력으로 저장한다 (다른 회원 것은 그대로)")
    void stopAllOfMemberStopsOnlyThatMember() {
        addTank(3, OWNER, 1000, 500, 700, 9);       // 같은 회원의 두 번째 물탱크
        service.start(1L, OWNER);
        service.start(3L, OWNER);
        service.start(2L, OTHER);
        advanceSeconds(10);
        manager.tickAll();

        assertEquals(2, service.stopAllOfMember(OWNER));

        assertFalse(manager.isRunning(1));
        assertFalse(manager.isRunning(3));
        assertTrue(manager.isRunning(2));           // 다른 회원 것은 계속 실행 중
        long stoppedRows = simulationMapper.rows.stream().filter(r -> "STOPPED".equals(r.getStatus())).count();
        assertEquals(2, stoppedRows);
    }

    @Test
    @DisplayName("실행 중인 것이 없으면 0개")
    void stopAllWhenNothingRunning() {
        assertEquals(0, service.stopAllOfMember(OWNER));
    }

    @Test
    @DisplayName("한 건의 이력 저장이 실패해도 나머지는 계속 종료한다")
    void stopAllContinuesWhenSaveFails() {
        addTank(3, OWNER, 1000, 500, 700, 9);
        service.start(1L, OWNER);
        service.start(3L, OWNER);
        simulationMapper.failOnFinish = true;

        assertEquals(2, service.stopAllOfMember(OWNER));   // 저장은 실패했지만 둘 다 종료되었다
        assertFalse(manager.isRunning(1));
        assertFalse(manager.isRunning(3));
    }

    // ---------- 5-6b: 관리자 강제 종료 ----------

    @Test
    @DisplayName("강제 종료: 주인 확인 없이 종료하고, 회원 본인이 종료한 것과 같이 이력(STOPPED)을 저장한다")
    void forceStopSavesHistory() {
        service.start(1L, OWNER);
        advanceSeconds(10);
        manager.tickAll();

        service.forceStop(1L);

        assertFalse(manager.isRunning(1));
        assertEquals("STOPPED", simulationMapper.rows.get(0).getStatus());
        assertTrue(simulationMapper.rows.get(0).getElapsedSec() >= 10.0);
    }

    @Test
    @DisplayName("실행 중이 아닌 것을 강제 종료하면 IllegalStateException")
    void forceStopNotRunning() {
        assertThrows(IllegalStateException.class, () -> service.forceStop(1L));
    }

    // ---------- 5-7: 목록의 "실행 중" 표시 ----------

    @Test
    @DisplayName("실행 중인 내 물탱크 번호만 돌려준다 (정지한 것, 남의 것은 제외)")
    void runningTankIdsOnlyMineAndRunning() {
        addTank(3, OWNER, 1000, 500, 700, 9);       // 내 두 번째 물탱크
        service.start(1L, OWNER);                   // 내 1번: 실행 중
        service.start(2L, OTHER);                   // 남의 2번: 실행 중
        // 내 3번: 정지 상태

        assertEquals(java.util.Set.of(1L), tankService.findRunningTankIds(OWNER));
        assertEquals(java.util.Set.of(2L), tankService.findRunningTankIds(OTHER));
    }

    @Test
    @DisplayName("종료하면 실행 중 목록에서 빠진다")
    void runningTankIdsAfterStop() {
        service.start(1L, OWNER);
        assertTrue(tankService.findRunningTankIds(OWNER).contains(1L));

        service.stop(1L, OWNER);

        assertTrue(tankService.findRunningTankIds(OWNER).isEmpty());
    }

    @Test
    @DisplayName("실행 중인 것이 없으면 빈 집합이고, 이 조회는 DB 를 읽지 않는다")
    void runningTankIdsEmptyWithoutDbRead() {
        int before = tankMapper.findByIdCalls;
        assertTrue(tankService.findRunningTankIds(OWNER).isEmpty());
        assertEquals(before, tankMapper.findByIdCalls);
    }

    private static com.watersim.dto.WaterTankFormDTO formOf(String name) {
        com.watersim.dto.WaterTankFormDTO form = new com.watersim.dto.WaterTankFormDTO();
        form.setName(name);
        form.setCapacity(1000);
        form.setInitialLevel(500);
        form.setTargetLevel(700);
        return form;
    }

    // 가짜 회원 Mapper: 회원 번호 -> 사용 여부
    static class FakeMemberMapper implements MemberMapper {
        final java.util.Map<Long, Boolean> enabled = new java.util.HashMap<>();

        @Override
        public MemberDTO findById(Long memberId) {
            if (!enabled.containsKey(memberId)) {
                return null;
            }
            MemberDTO m = new MemberDTO();
            m.setMemberId(memberId);
            m.setEnabled(enabled.get(memberId));
            return m;
        }

        @Override public List<MemberDTO> findAll() { return List.of(); }
        @Override public MemberDTO findByUserId(String userId) { return null; }
        @Override public int countByUserId(String userId) { return 0; }
        @Override public void insert(MemberDTO member) { }
        @Override public void updateEnabled(Long memberId, boolean value) { enabled.put(memberId, value); }
    }


    static class FakeTankMapper implements WaterTankMapper {
        final List<WaterTankDTO> tanks = new ArrayList<>();
        int findByIdCalls = 0; // DB 조회가 몇 번 일어났는지 센다
        int updateCalls = 0;   // 수정/삭제가 DB 까지 갔는지 센다
        int deleteCalls = 0;

        @Override
        public List<WaterTankDTO> findByMemberId(Long memberId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public WaterTankDTO findByIdAndMemberId(Long tankId, Long memberId) {
            findByIdCalls++;
            return tanks.stream()
                    .filter(t -> t.getTankId().equals(tankId) && t.getMemberId().equals(memberId))
                    .findFirst()
                    .orElse(null);
        }

        @Override
        public int countByMemberId(Long memberId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void insert(WaterTankDTO tank) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int update(WaterTankDTO tank) {
            updateCalls++;
            return 1;
        }

        @Override
        public int deleteByIdAndMemberId(Long tankId, Long memberId) {
            deleteCalls++;
            return 1;
        }
    }

    static class FakeOutletMapper implements WaterOutletMapper {
        final List<WaterOutletDTO> outlets = new ArrayList<>();
        private final FakeTankMapper tankMapper;

        FakeOutletMapper(FakeTankMapper tankMapper) {
            this.tankMapper = tankMapper;
        }

        @Override
        public void insert(WaterOutletDTO outlet) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<WaterOutletDTO> findByTankIdAndMemberId(Long tankId, Long memberId) {
            // 실제 SQL 처럼 "그 물탱크가 내 것일 때만" 수도를 돌려준다
            boolean mine = tankMapper.tanks.stream()
                    .anyMatch(t -> t.getTankId().equals(tankId) && t.getMemberId().equals(memberId));
            if (!mine) {
                return List.of();
            }
            return outlets.stream().filter(o -> o.getTankId().equals(tankId)).toList();
        }
    }

    // ---------- 이력 저장용 가짜 Mapper ----------

    static class FakeSimulationMapper implements SimulationMapper {
        final List<SimulationDTO> rows = new ArrayList<>();
        long nextId = 100;
        boolean failOnInsert = false;
        boolean failOnFinish = false;

        @Override
        public void insert(SimulationDTO simulation) {
            if (failOnInsert) {
                throw new IllegalStateException("저장 실패(시험용)");
            }
            simulation.setSimulationId(nextId++);   // 실제 DB 의 자동 번호처럼
            rows.add(simulation);
        }

        @Override
        public int finish(SimulationDTO simulation) {
            if (failOnFinish) {
                throw new IllegalStateException("저장 실패(시험용)");
            }
            for (SimulationDTO row : rows) {
                // 실제 SQL 처럼 "번호가 같고 RUNNING 인 행"만 바꾼다
                if (row.getSimulationId().equals(simulation.getSimulationId()) && "RUNNING".equals(row.getStatus())) {
                    row.setStatus(simulation.getStatus());
                    row.setEndedAt(simulation.getEndedAt());
                    row.setElapsedSec(simulation.getElapsedSec());
                    row.setOnoffFinalLevel(simulation.getOnoffFinalLevel());
                    row.setPidFinalLevel(simulation.getPidFinalLevel());
                    row.setOnoffMae(simulation.getOnoffMae());
                    row.setOnoffReachSec(simulation.getOnoffReachSec());
                    row.setOnoffMaxDev(simulation.getOnoffMaxDev());
                    row.setOnoffPumpStarts(simulation.getOnoffPumpStarts());
                    row.setOnoffTotalInflow(simulation.getOnoffTotalInflow());
                    row.setPidMae(simulation.getPidMae());
                    row.setPidReachSec(simulation.getPidReachSec());
                    row.setPidMaxDev(simulation.getPidMaxDev());
                    row.setPidPumpStarts(simulation.getPidPumpStarts());
                    row.setPidTotalInflow(simulation.getPidTotalInflow());
                    return 1;
                }
            }
            return 0;
        }

        @Override
        public int abortAllRunning() {
            int count = 0;
            for (SimulationDTO row : rows) {
                if ("RUNNING".equals(row.getStatus())) {
                    row.setStatus("ABORTED");
                    row.setEndedAt(java.time.LocalDateTime.now());
                    count++;
                }
            }
            return count;
        }
    }

    static class FakeHistoryMapper implements SimulationHistoryMapper {
        final List<SimulationHistoryDTO> rows = new ArrayList<>();
        Long lastSimulationId;

        @Override
        public void insertAll(Long simulationId, List<SimulationHistoryDTO> list) {
            lastSimulationId = simulationId;
            rows.addAll(list);
        }
    }

    static class FakeOutletUsageMapper implements OutletUsageMapper {
        final List<OutletUsageDTO> rows = new ArrayList<>();

        @Override
        public void insertAll(Long simulationId, List<OutletUsageDTO> list) {
            rows.addAll(list);
        }
    }
}
