package org.example.rsis.domain.common;

import java.util.List;
import java.util.function.Function;

/** 한 페이지의 결과와 전체 건수. */
public record PageResult<T>(List<T> items, PageRequest request, long totalCount) {

    public PageResult {
        items = List.copyOf(items);
    }

    public int totalPages() {
        return (int) Math.max(1, (totalCount + request.size() - 1) / request.size());
    }

    public boolean isEmpty() {
        return totalCount == 0;
    }

    /** 화면 표시용 "1–6 / 128건"의 시작·끝 번호(1부터). 결과가 없으면 0. */
    public long firstIndex() {
        return items.isEmpty() ? 0 : request.offset() + 1L;
    }

    public long lastIndex() {
        return items.isEmpty() ? 0 : request.offset() + (long) items.size();
    }

    public <R> PageResult<R> map(Function<? super T, ? extends R> mapper) {
        return new PageResult<>(items.stream().<R>map(mapper).toList(), request, totalCount);
    }
}
