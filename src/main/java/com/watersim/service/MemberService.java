package com.watersim.service;

import com.watersim.dto.MemberDTO;
import com.watersim.dto.MemberSignupDTO;
import com.watersim.mapper.MemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberMapper memberMapper;
    private final PasswordEncoder passwordEncoder;
    private final SimulationService simulationService; // 비활성화할 때 실행 중인 시뮬레이션을 종료하려고 쓴다

    // 전체 회원 목록 조회
    public List<MemberDTO> findAll() {
        return memberMapper.findAll();
    }

    // 아이디로 회원 1명 조회 (없으면 null)
    public MemberDTO findByUserId(String userId) {
        return memberMapper.findByUserId(userId);
    }

    // 아이디 중복 여부 (true = 이미 사용 중)
    public boolean isUserIdDuplicated(String userId) {
        return memberMapper.countByUserId(userId) > 0;
    }

    // 회원가입
    public void signup(MemberSignupDTO dto) {
        MemberDTO member = new MemberDTO();
        member.setUserId(dto.getUserId());
        member.setName(dto.getName());
        member.setPassword(passwordEncoder.encode(dto.getPassword()));
        member.setRole("USER");
        member.setEnabled(true);
        memberMapper.insert(member);
    }

    // 회원 비활성화/활성화 (관리자 기능)
    // targetMemberId : 상태를 바꿀 회원 번호
    // enabled        : true = 활성화, false = 비활성화
    // adminMemberId  : 지금 이 작업을 하는 관리자의 회원 번호
    // 규칙을 어기면 IllegalArgumentException 을 던진다. Controller 가 잡아서 화면에 메시지로 보여준다
    // 돌려주는 값: 이때 종료된 "실행 중이던 시뮬레이션"의 개수 (활성화하거나 실행 중인 것이 없으면 0)
    public int changeEnabled(Long targetMemberId, boolean enabled, Long adminMemberId) {
        // 규칙 1) 관리자는 자기 자신을 비활성화할 수 없다 (본인이 로그인 못 하게 되는 사고 방지)
        if (targetMemberId.equals(adminMemberId)) {
            throw new IllegalArgumentException("error.member.selfChange");
        }

        // 규칙 2) 존재하는 회원이어야 한다
        MemberDTO target = memberMapper.findById(targetMemberId);
        if (target == null) {
            throw new IllegalArgumentException("error.member.notFound");
        }

        // 먼저 DB 에서 비활성화한 뒤에 시뮬레이션을 종료한다.
        // 순서가 반대이면, 종료한 직후 그 회원이 다시 시작하는 틈이 생길 수 있다 (시작할 때 DB 의 사용 여부를 확인하기 때문)
        memberMapper.updateEnabled(targetMemberId, enabled);

        if (!enabled) {
            return simulationService.stopAllOfMember(targetMemberId);
        }
        return 0;
    }
}
