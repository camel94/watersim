package com.watersim.mapper;

import com.watersim.dto.OutletUsageDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OutletUsageMapper {

    // 수도 켜기/끄기 기록 여러 줄을 한 번에 저장한다
    void insertAll(@Param("simulationId") Long simulationId, @Param("list") List<OutletUsageDTO> list);
}
