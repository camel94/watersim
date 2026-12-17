package com.watersim.mapper;

import com.watersim.dto.MemberDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface MemberMapper {

    // 전체 회원 목록 조회 (관리자 화면용)
    List<MemberDTO> findAll();

    // 회원 번호로 1명 조회. 없으면 null
    MemberDTO findById(@Param("memberId") Long memberId);

    // 아이디로 회원 1명 조회 (로그인 때 사용). 없으면 null
    MemberDTO findByUserId(@Param("userId") String userId);

    // 같은 아이디를 가진 회원이 몇 명인지 (중복 확인용. 0이면 사용 가능)
    int countByUserId(@Param("userId") String userId);

    // 회원 등록 (회원가입)
    void insert(MemberDTO member);

    // 회원의 사용 여부(enabled)를 변경 (비활성화/활성화)
    void updateEnabled(@Param("memberId") Long memberId, @Param("enabled") boolean enabled);
}