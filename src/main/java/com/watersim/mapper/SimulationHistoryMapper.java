package com.watersim.mapper;

import com.watersim.dto.SimulationHistoryDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SimulationHistoryMapper {

    // 상태 기록 여러 줄을 한 번에 저장한다 (줄마다 따로 저장하면 DB 접근이 수백 번이 된다)
    void insertAll(@Param("simulationId") Long simulationId, @Param("list") List<SimulationHistoryDTO> list);
}
