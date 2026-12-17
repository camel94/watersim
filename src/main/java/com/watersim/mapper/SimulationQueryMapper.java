package com.watersim.mapper;

import com.watersim.dto.OutletUsageDTO;
import com.watersim.dto.SimulationDTO;
import com.watersim.dto.SimulationHistoryDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

// 시뮬레이션 이력을 "읽기만" 하는 Mapper
// (저장은 SimulationMapper / SimulationHistoryMapper / OutletUsageMapper 가 맡고, 조회는 여기로 나눠 두었다)
@Mapper
public interface SimulationQueryMapper {

    // 내 이력 중 한 페이지 분량 (최근 것부터). offset 개를 건너뛰고 limit 개를 가져온다
    //   예: 한 페이지 10개일 때 2페이지 -> limit 10, offset 10
    List<SimulationDTO> findPageByMemberId(@Param("memberId") Long memberId,
                                           @Param("limit") int limit,
                                           @Param("offset") long offset);

    // 내 이력 전체 개수 (전체 페이지 수를 계산하려고 쓴다)
    long countByMemberId(@Param("memberId") Long memberId);

    // 이력 1건 (내 것이 아니거나 없는 번호이면 null)
    SimulationDTO findByIdAndMemberId(@Param("simulationId") Long simulationId, @Param("memberId") Long memberId);

    // 한 시뮬레이션의 상태 기록 (시간 순서)
    List<SimulationHistoryDTO> findHistory(@Param("simulationId") Long simulationId);

    // 한 시뮬레이션의 수도 켜기/끄기 기록 (시간 순서)
    List<OutletUsageDTO> findOutletEvents(@Param("simulationId") Long simulationId);
}