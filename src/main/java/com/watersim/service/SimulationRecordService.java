package com.watersim.service;

import com.watersim.dto.PageResult;
import com.watersim.dto.SimulationChartDTO;
import com.watersim.dto.SimulationDTO;
import com.watersim.exception.ResourceNotFoundException;
import com.watersim.mapper.SimulationQueryMapper;
import org.springframework.stereotype.Service;

import java.util.List;

// 시뮬레이션 "이력 조회" Service (내 이력만 볼 수 있다)
@Service
public class SimulationRecordService {

    // 한 페이지에 보여 줄 이력 개수
    public static final int PAGE_SIZE = 10;

    private static final String NOT_FOUND = "error.history.notFound";

    private final SimulationQueryMapper queryMapper;

    public SimulationRecordService(SimulationQueryMapper queryMapper) {
        this.queryMapper = queryMapper;
    }

    // 내 이력 한 페이지 (최근 것부터)
    //   요청한 페이지 번호가 범위를 벗어나면(0, 음수, 너무 큰 수) 가장 가까운 페이지로 맞춘다.
    //   그래서 주소창에 이상한 번호를 넣어도 오류 없이 처음이나 마지막 페이지가 보인다
    public PageResult<SimulationDTO> findPage(Long memberId, int requestedPage) {
        long total = queryMapper.countByMemberId(memberId);
        int totalPages = (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);

        // 1 이상, 마지막 페이지 이하로 맞춘다 (이력이 없으면 1페이지)
        int page = Math.max(1, Math.min(requestedPage, Math.max(totalPages, 1)));
        long offset = (long) (page - 1) * PAGE_SIZE; // 이력이 아주 많아져도 곱셈이 넘치지 않도록 long 으로 계산한다

        List<SimulationDTO> items = total == 0
                ? List.of() // 이력이 없으면 목록 조회는 하지 않는다
                : queryMapper.findPageByMemberId(memberId, PAGE_SIZE, offset);
        return new PageResult<>(items, page, PAGE_SIZE, total);
    }

    // 주소의 page=... 글자를 숫자로 바꾼다. 없거나 숫자가 아니면 1페이지
    public static int parsePage(String text) {
        if (text == null || text.isBlank()) {
            return 1;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 1; // "abc" 나 int 범위를 넘는 큰 수
        }
    }

    // 내 이력 1건. 없는 번호이거나 남의 이력이면 같은 메시지로 예외 (남의 이력이 존재하는지도 알 수 없게 한다)
    public SimulationDTO getMine(Long simulationId, Long memberId) {
        SimulationDTO simulation = queryMapper.findByIdAndMemberId(simulationId, memberId);
        if (simulation == null) {
            throw new ResourceNotFoundException(NOT_FOUND);
        }
        return simulation;
    }

    // 그래프용 데이터. 먼저 내 이력인지 확인한 뒤에만 기록을 읽는다
    public SimulationChartDTO getChartData(Long simulationId, Long memberId) {
        getMine(simulationId, memberId);
        return new SimulationChartDTO(
                queryMapper.findHistory(simulationId),
                queryMapper.findOutletEvents(simulationId));
    }
}
