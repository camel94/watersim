package com.watersim.service;

import com.watersim.dto.WaterOutletDTO;
import com.watersim.dto.WaterTankDTO;
import com.watersim.dto.WaterTankFormDTO;
import com.watersim.exception.ResourceNotFoundException;
import com.watersim.mapper.WaterOutletMapper;
import com.watersim.mapper.WaterTankMapper;
import com.watersim.runtime.SimulationManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class WaterTankService {

    // 한 회원이 만들 수 있는 물탱크 최대 개수
    public static final int MAX_TANKS_PER_MEMBER = 3;

    private final WaterTankMapper waterTankMapper;
    private final WaterOutletMapper waterOutletMapper;
    private final SimulationManager simulationManager; // 실행 중인 물탱크는 수정/삭제하지 못하게 막으려고 쓴다

    // 내 물탱크 목록 조회
    public List<WaterTankDTO> findByMemberId(Long memberId) {
        return waterTankMapper.findByMemberId(memberId);
    }

    // 내 물탱크 중 지금 시뮬레이션이 실행 중인 물탱크 번호들 (목록 화면의 "실행 중" 표시용)
    // 실행 여부는 메모리(SimulationManager)에 있으므로 DB 를 조회하지 않는다
    public Set<Long> findRunningTankIds(Long memberId) {
        return new HashSet<>(simulationManager.tankIdsOfMember(memberId));
    }

    // 내 물탱크 1개 조회 (없는 번호이거나 남의 물탱크이면 같은 메시지로 예외)
    public WaterTankDTO getMyTank(Long tankId, Long memberId) {
        WaterTankDTO tank = waterTankMapper.findByIdAndMemberId(tankId, memberId);
        if (tank == null) {
            throw new ResourceNotFoundException("error.tank.notFound");
        }
        return tank;
    }

    // 내 물탱크의 수도 목록 조회 (남의 물탱크이면 빈 목록)
    public List<WaterOutletDTO> findOutlets(Long tankId, Long memberId) {
        return waterOutletMapper.findByTankIdAndMemberId(tankId, memberId);
    }

    // 더 이상 물탱크를 만들 수 없는지 (true = 이미 최대 개수)
    public boolean isLimitReached(Long memberId) {
        return waterTankMapper.countByMemberId(memberId) >= MAX_TANKS_PER_MEMBER;
    }

    // 물탱크 등록 + 기본 수도 4개 자동 생성
    @Transactional
    public void register(Long memberId, WaterTankFormDTO form) {
        if (isLimitReached(memberId)) {
            // 문구는 messages 파일의 error.tank.max ({0} = 최대 개수). 화면 쪽에서 MAX_TANKS_PER_MEMBER 를 넘겨 채운다
            throw new IllegalArgumentException("error.tank.max");
        }

        WaterTankDTO tank = new WaterTankDTO();
        tank.setMemberId(memberId);
        tank.setName(form.getName());
        tank.setCapacity(form.getCapacity());
        tank.setInitialLevel(form.getInitialLevel());
        tank.setTargetLevel(form.getTargetLevel());

        waterTankMapper.insert(tank);

        addDefaultOutlet(tank.getTankId(), "샤워", 10);
        addDefaultOutlet(tank.getTankId(), "설거지", 6);
        addDefaultOutlet(tank.getTankId(), "세차", 15);
        addDefaultOutlet(tank.getTankId(), "세탁기", 8);
    }

    // 물탱크 수정
    public void update(Long tankId, Long memberId, WaterTankFormDTO form) {
        // 규칙: 시뮬레이션이 실행 중이면 수정할 수 없다 (실행 중인 계산과 DB 설정이 어긋나는 것을 막는다)
        requireNotRunning(tankId, memberId);

        WaterTankDTO tank = new WaterTankDTO();
        tank.setTankId(tankId);
        tank.setMemberId(memberId); // 주인 확인용 (SQL 의 where 조건에 사용된다)
        tank.setName(form.getName());
        tank.setCapacity(form.getCapacity());
        tank.setInitialLevel(form.getInitialLevel());
        tank.setTargetLevel(form.getTargetLevel());

        // update 의 결과는 "수정된 줄 수". 0이면 내 물탱크가 아니거나 없는 번호라는 뜻이다
        int updatedRows = waterTankMapper.update(tank);
        if (updatedRows == 0) {
            throw new ResourceNotFoundException("error.tank.notFound");
        }
    }

    // 물탱크 삭제 (수도는 DB가 자동으로 같이 삭제한다)
    public void delete(Long tankId, Long memberId) {
        // 규칙: 시뮬레이션이 실행 중인 물탱크는 삭제할 수 없다
        requireNotRunning(tankId, memberId);

        // delete 의 결과는 "삭제된 줄 수". 0이면 내 물탱크가 아니거나 없는 번호라는 뜻이다
        int deletedRows = waterTankMapper.deleteByIdAndMemberId(tankId, memberId);
        if (deletedRows == 0) {
            throw new ResourceNotFoundException("error.tank.notFound");
        }
    }

    // 수정/삭제 화면에 들어가기 전에도 같은 규칙을 확인할 수 있게 public 으로 열어 둔다
    // 순서가 중요하다: 먼저 "내 물탱크인지" 확인한다 (남의 물탱크이면 404).
    //   이 순서를 바꾸면, 남의 물탱크가 실행 중인지 아닌지가 메시지로 드러나 버린다
    public void requireNotRunning(Long tankId, Long memberId) {
        getMyTank(tankId, memberId);
        if (simulationManager.isRunning(tankId)) {
            throw new IllegalStateException("error.tank.running");
        }
    }

    // 수도 1개를 만들어 저장하는 도우미 메서드
    private void addDefaultOutlet(Long tankId, String name, int flowRate) {
        WaterOutletDTO outlet = new WaterOutletDTO();
        outlet.setTankId(tankId);
        outlet.setName(name);
        outlet.setFlowRate(flowRate);
        waterOutletMapper.insert(outlet);
    }
}
