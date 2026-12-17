package com.watersim.mapper;

import com.watersim.dto.WaterTankDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface WaterTankMapper {

    // 특정 회원이 가진 물탱크 목록 조회
    List<WaterTankDTO> findByMemberId(@Param("memberId") Long memberId);

    // 물탱크 1개 조회 (내 것일 때만). 없거나 남의 것이면 null
    WaterTankDTO findByIdAndMemberId(@Param("tankId") Long tankId, @Param("memberId") Long memberId);

    // 특정 회원이 가진 물탱크 개수 (최대 개수 검사용)
    int countByMemberId(@Param("memberId") Long memberId);

    // 물탱크 등록. 등록 후 자동 생성된 물탱크 번호가 tank 객체의 tankId 에 채워진다
    void insert(WaterTankDTO tank);

    // 물탱크 수정. 반환값은 "실제로 수정된 줄 수"이다.
    // 0 이면 수정된 것이 없다는 뜻 (없는 번호이거나 남의 물탱크)
    int update(WaterTankDTO tank);

    // 물탱크 삭제. 반환값은 "실제로 삭제된 줄 수" (0 이면 없는 번호이거나 남의 물탱크)
    int deleteByIdAndMemberId(@Param("tankId") Long tankId, @Param("memberId") Long memberId);
}
