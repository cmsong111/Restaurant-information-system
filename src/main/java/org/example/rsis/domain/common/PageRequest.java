package org.example.rsis.domain.common;

/** 1부터 시작하는 페이지 번호와 페이지 크기. */
public record PageRequest(int page, int size) {

    public PageRequest {
        if (page < 1) {
            throw new IllegalArgumentException("page는 1 이상이어야 합니다: " + page);
        }
        if (size < 1 || size > 200) {
            throw new IllegalArgumentException("size는 1~200이어야 합니다: " + size);
        }
    }

    public int offset() {
        return (page - 1) * size;
    }
}
