package com.watersim.mapper;

import com.watersim.dto.WaterOutletDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface WaterOutletMapper {

    // 수도 등록
    void insert(WaterOutletDTO outlet);

    // 물탱크의 수도 목록 조회 (그 물탱크가 내 것일 때만 조회된다)
    List<WaterOutletDTO> findByTankIdAndMemberId(@Param("tankId") Long tankId, @Param("memberId") Long memberId);
}