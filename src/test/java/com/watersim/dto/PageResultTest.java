package com.watersim.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 페이지 정보(PageResult) 계산 확인 테스트: 화면의 이전/다음 버튼과 페이지 번호 목록이 이 계산을 쓴다
class PageResultTest {

    private static PageResult<String> page(int number, long total) {
        return new PageResult<>(List.of(), number, 10, total);
    }

    @Test
    @DisplayName("전체 페이지 수: 올림 계산")
    void totalPages() {
        assertEquals(0, page(1, 0).totalPages());
        assertEquals(1, page(1, 1).totalPages());
        assertEquals(1, page(1, 10).totalPages());
        assertEquals(2, page(1, 11).totalPages());
        assertEquals(3, page(1, 25).totalPages());
    }

    @Test
    @DisplayName("이전/다음 여부")
    void prevNext() {
        assertFalse(page(1, 25).hasPrev());
        assertTrue(page(1, 25).hasNext());
        assertTrue(page(2, 25).hasPrev());
        assertTrue(page(2, 25).hasNext());
        assertTrue(page(3, 25).hasPrev());
        assertFalse(page(3, 25).hasNext());
        assertFalse(page(1, 0).hasNext());
    }

    @Test
    @DisplayName("번호의 시작값(startIndex)")
    void startIndex() {
        assertEquals(0L, page(1, 25).startIndex());
        assertEquals(10L, page(2, 25).startIndex());
        assertEquals(20L, page(3, 25).startIndex());
    }

    @Test
    @DisplayName("페이지 번호 목록: 페이지가 5개 이하이면 전부")
    void fewPages() {
        assertEquals(List.of(), page(1, 0).pageNumbers());
        assertEquals(List.of(1), page(1, 5).pageNumbers());
        assertEquals(List.of(1, 2, 3), page(2, 25).pageNumbers());
    }

    @Test
    @DisplayName("페이지 번호 목록: 많으면 현재 페이지 주변 5개 (처음과 끝에서는 5개를 유지)")
    void manyPages() {
        // 총 20페이지 (200건)
        assertEquals(List.of(1, 2, 3, 4, 5), page(1, 200).pageNumbers());
        assertEquals(List.of(1, 2, 3, 4, 5), page(3, 200).pageNumbers());
        assertEquals(List.of(2, 3, 4, 5, 6), page(4, 200).pageNumbers());
        assertEquals(List.of(8, 9, 10, 11, 12), page(10, 200).pageNumbers());
        assertEquals(List.of(16, 17, 18, 19, 20), page(18, 200).pageNumbers());
        assertEquals(List.of(16, 17, 18, 19, 20), page(20, 200).pageNumbers());
    }
}