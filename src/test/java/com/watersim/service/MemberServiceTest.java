package com.watersim.service;

import com.watersim.dto.MemberDTO;
import com.watersim.mapper.MemberMapper;
import com.watersim.runtime.SimulationManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// MemberService.changeEnabled 확인 테스트 (회원 비활성화 규칙 + 실행 중 시뮬레이션 종료)
// SimulationService 는 진짜를 쓰되, 안에서 쓰는 Mapper 들은 가짜로 바꿔 끼운다
class MemberServiceTest {

    private static final long ADMIN = 1L;
    private static final long USER = 2L;

    private final AtomicLong clock = new AtomicLong(0);
    private final SimulationManager manager = new SimulationManager(clock::get);
    private final FakeMemberMapper memberMapper = new FakeMemberMapper();
    private final StubSimulationService simulationService = new StubSimulationService(manager);
    private final MemberService service = new MemberService(memberMapper, new NoopEncoder(), simulationService);

    MemberServiceTest() {
        memberMapper.members.put(ADMIN, member(ADMIN, true));
        memberMapper.members.put(USER, member(USER, true));
    }

    @Test
    @DisplayName("회원을 비활성화하면 DB 에 반영되고, 실행 중이던 시뮬레이션 개수를 돌려준다")
    void disableStopsSimulations() {
        simulationService.stoppedCount = 2;   // 가짜: 이 회원은 2개를 실행 중이었다

        int stopped = service.changeEnabled(USER, false, ADMIN);

        assertEquals(2, stopped);
        assertFalse(memberMapper.members.get(USER).getEnabled());
        assertEquals(List.of(USER), simulationService.stopRequestedFor);
    }

    @Test
    @DisplayName("비활성화는 DB 를 먼저 바꾸고, 그다음에 시뮬레이션을 종료한다 (순서)")
    void databaseIsUpdatedBeforeStopping() {
        simulationService.onStop = () -> assertFalse(memberMapper.members.get(USER).getEnabled());

        service.changeEnabled(USER, false, ADMIN);

        assertTrue(simulationService.stopCalled);
    }

    @Test
    @DisplayName("활성화할 때는 시뮬레이션을 건드리지 않는다")
    void enableDoesNotStopAnything() {
        memberMapper.members.get(USER).setEnabled(false);

        int stopped = service.changeEnabled(USER, true, ADMIN);

        assertEquals(0, stopped);
        assertTrue(memberMapper.members.get(USER).getEnabled());
        assertFalse(simulationService.stopCalled);
    }

    @Test
    @DisplayName("본인 계정은 바꿀 수 없고, 그때 시뮬레이션도 종료하지 않는다")
    void cannotChangeSelf() {
        assertThrows(IllegalArgumentException.class, () -> service.changeEnabled(ADMIN, false, ADMIN));
        assertTrue(memberMapper.members.get(ADMIN).getEnabled());
        assertFalse(simulationService.stopCalled);
    }

    @Test
    @DisplayName("없는 회원이면 예외이고 시뮬레이션도 종료하지 않는다")
    void unknownMember() {
        assertThrows(IllegalArgumentException.class, () -> service.changeEnabled(99L, false, ADMIN));
        assertFalse(simulationService.stopCalled);
    }

    // ---------- 가짜들 ----------

    private static MemberDTO member(long id, boolean enabled) {
        MemberDTO m = new MemberDTO();
        m.setMemberId(id);
        m.setEnabled(enabled);
        return m;
    }

    static class FakeMemberMapper implements MemberMapper {
        final Map<Long, MemberDTO> members = new HashMap<>();

        @Override public List<MemberDTO> findAll() { return List.copyOf(members.values()); }
        @Override public MemberDTO findById(Long memberId) { return members.get(memberId); }
        @Override public MemberDTO findByUserId(String userId) { return null; }
        @Override public int countByUserId(String userId) { return 0; }
        @Override public void insert(MemberDTO member) { }
        @Override public void updateEnabled(Long memberId, boolean enabled) { members.get(memberId).setEnabled(enabled); }
    }

    // stopAllOfMember 만 가짜로 바꾼 SimulationService (이 테스트는 "MemberService 가 올바르게 부르는가"만 본다)
    static class StubSimulationService extends SimulationService {
        int stoppedCount;
        boolean stopCalled;
        Runnable onStop = () -> { };
        final java.util.ArrayList<Long> stopRequestedFor = new java.util.ArrayList<>();

        StubSimulationService(SimulationManager manager) {
            super(null, manager, null, null);
        }

        @Override
        public int stopAllOfMember(Long memberId) {
            stopCalled = true;
            stopRequestedFor.add(memberId);
            onStop.run();
            return stoppedCount;
        }
    }

    static class NoopEncoder implements PasswordEncoder {
        @Override public String encode(CharSequence raw) { return raw.toString(); }
        @Override public boolean matches(CharSequence raw, String encoded) { return raw.toString().equals(encoded); }
    }
}
