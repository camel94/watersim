package com.watersim.mapper;

import com.watersim.dto.SimulationDTO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SimulationMapper {

    // 시뮬레이션 시작 기록. 저장 후 생성된 번호가 simulation.simulationId 에 채워진다
    void insert(SimulationDTO simulation);

    // 시뮬레이션 종료 결과 저장. 실행 중(RUNNING)인 행만 바꾸고, 바뀐 줄 수를 돌려준다
    int finish(SimulationDTO simulation);

    // 서버가 꺼지면서 끝나지 못한 시뮬레이션(RUNNING)을 모두 ABORTED 로 바꾼다. 바뀐 줄 수를 돌려준다
    int abortAllRunning();
}
