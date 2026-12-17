package com.watersim.mapper;

import com.watersim.dto.AdminSimulationRowDTO;
import com.watersim.dto.SimulationStatsDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

// 관리자 화면용 조회 Mapper (읽기만 한다)
@Mapper
public interface AdminSimulationMapper {

    // 시뮬레이션 번호들에 해당하는 행 + 회원 정보
    List<AdminSimulationRowDTO> findRowsByIds(@Param("ids") List<Long> ids);

    // 전체 통계 (한 번의 집계 쿼리). 이력이 없어도 항상 한 줄이 나온다
    SimulationStatsDTO selectStats();
}
