package org.example.rsis.ui.screens.explore;

import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;

import java.util.Optional;

/**
 * 탐색 흐름 상태(앱 실행 동안 유지). 상세로 갔다가 돌아와도 검색어·필터·정렬·페이지·선택·결과를 그대로 복원한다.
 * Swing 컴포넌트·JPA 엔티티·토큰은 넣지 않는다.
 *
 * @param requestNo  화면에 표시할 조회 번호(Figma 23 "요청 #14")
 * @param catalogEmpty 필터 없이도 결과가 0건 — 첫 실행 빈 카탈로그(Figma 18)
 */
public record ExploreState(
        StoreSearchCriteria criteria,
        int page,
        Phase phase,
        Optional<PageResult<StoreSummary>> result,
        Optional<String> errorCode,
        Optional<StoreSummary> selected,
        boolean catalogEmpty,
        long requestNo) {

    public enum Phase {
        /** 아직 조회하지 않음(또는 화면을 떠나며 취소됨). */
        NOT_LOADED,
        /** 이전 결과 없이 조회 중 — 스켈레톤. */
        LOADING,
        /** 이전 결과를 유지한 채 새 조건 조회 중 — 갱신 중 막대. */
        REFRESHING,
        READY,
        FAILED
    }

    public static final ExploreState INITIAL = new ExploreState(
            StoreSearchCriteria.ALL, 1, Phase.NOT_LOADED, Optional.empty(), Optional.empty(), Optional.empty(), false, 0);

    public boolean isBusy() {
        return phase == Phase.LOADING || phase == Phase.REFRESHING;
    }

    ExploreState requesting(StoreSearchCriteria nextCriteria, int nextPage, long nextRequestNo) {
        Phase next = result.isPresent() ? Phase.REFRESHING : Phase.LOADING;
        return new ExploreState(nextCriteria, nextPage, next, result, Optional.empty(), selected, catalogEmpty, nextRequestNo);
    }

    ExploreState loaded(PageResult<StoreSummary> page) {
        Optional<StoreSummary> keep = selected
                .flatMap(s -> page.items().stream().filter(i -> i.id() == s.id()).findFirst())
                .or(() -> page.items().stream().findFirst());
        boolean empty = page.isEmpty() && criteria.isUnfiltered();
        return new ExploreState(criteria, page.request().page(), Phase.READY, Optional.of(page), Optional.empty(), keep, empty, requestNo);
    }

    ExploreState failed(String code) {
        return new ExploreState(criteria, page, Phase.FAILED, result, Optional.of(code), selected, catalogEmpty, requestNo);
    }

    ExploreState cancelled() {
        return new ExploreState(criteria, page, result.isPresent() ? Phase.READY : Phase.NOT_LOADED,
                result, errorCode, selected, catalogEmpty, requestNo);
    }

    ExploreState withSelected(StoreSummary store) {
        return new ExploreState(criteria, page, phase, result, errorCode, Optional.ofNullable(store), catalogEmpty, requestNo);
    }

    /** 상세 화면 상단에 보여 줄 유지된 검색 조건: "검색 상태 유지됨 · 해운대구 · 한식 · ‘국밥’ · 2페이지". */
    public String retainedSearchLabel() {
        java.util.List<String> parts = new java.util.ArrayList<>();
        parts.add("검색 상태 유지됨");
        criteria.district().ifPresent(d -> parts.add(d.label()));
        criteria.category().ifPresent(c -> parts.add(c.label()));
        criteria.certifications().stream().sorted().forEach(c -> parts.add(c.label()));
        if (!criteria.query().isBlank()) {
            parts.add("‘" + criteria.query().strip() + "’");
        }
        if (page > 1) {
            parts.add(page + "페이지");
        }
        return String.join(" · ", parts);
    }
}
