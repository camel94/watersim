package com.watersim.dto;

import java.util.ArrayList;
import java.util.List;

// 목록을 "한 페이지 분량"으로 나눠 담는 결과 (페이지 나누기용)
//   items      : 이 페이지에 보여 줄 항목들
//   number     : 현재 페이지 번호 (1부터)
//   size       : 한 페이지에 보여 줄 개수
//   totalCount : 전체 항목 수
// <T> : 어떤 종류의 항목이든 담을 수 있게 하는 "제네릭" 문법 (이력뿐 아니라 다른 목록에도 재사용할 수 있다)
public record PageResult<T>(List<T> items, int number, int size, long totalCount) {

    private static final int WINDOW = 5; // 화면에 한 번에 보여 줄 페이지 번호 개수

    // 전체 페이지 수 (항목이 하나도 없으면 0)
    public int totalPages() {
        return (int) ((totalCount + size - 1) / size);
    }

    // 이 페이지 앞에 있는 항목 수. "이어지는 번호"의 시작값이 된다 (2페이지의 첫 줄은 10 + 1 = 11번)
    public long startIndex() {
        return (long) (number - 1) * size;
    }

    public boolean hasPrev() {
        return number > 1;
    }

    public boolean hasNext() {
        return number < totalPages();
    }

    // 화면에 보여 줄 페이지 번호들. 현재 페이지가 가운데 오도록 최대 5개 (예: 현재 7 -> 5 6 7 8 9)
    public List<Integer> pageNumbers() {
        int total = totalPages();
        List<Integer> numbers = new ArrayList<>();
        if (total == 0) {
            return numbers;
        }
        int start = Math.max(1, number - WINDOW / 2);
        int end = Math.min(total, start + WINDOW - 1);
        start = Math.max(1, end - WINDOW + 1); // 끝에 가까우면 앞쪽으로 당겨서 5개를 채운다
        for (int n = start; n <= end; n++) {
            numbers.add(n);
        }
        return numbers;
    }
}