package org.example.rsis.domain.store;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 탐색 화면의 검색 조건. 삭제한 음식점은 항상 제외한다.
 *
 * @param query          음식점 이름(띄어쓰기·기호 무시)·주소에서 찾을 말. 비어 있으면 조건 없음
 * @param certifications 모두 만족해야 하는 인증(AND)
 */
public record StoreSearchCriteria(
        String query,
        Optional<BusanDistrict> district,
        Optional<FoodType> category,
        Set<Certification> certifications,
        Sort sort) {

    public enum Sort {
        /** 가나다순(상호) */
        NAME_ASC("가나다순"),
        /** 최근 갱신순 */
        UPDATED_DESC("최근 갱신순");

        private final String label;

        Sort(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public static final StoreSearchCriteria ALL = new StoreSearchCriteria(
            "", Optional.empty(), Optional.empty(), Set.of(), Sort.NAME_ASC);

    public StoreSearchCriteria {
        query = query == null ? "" : query.strip();
        Objects.requireNonNull(district, "district");
        Objects.requireNonNull(category, "category");
        certifications = certifications.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(certifications));
        Objects.requireNonNull(sort, "sort");
    }

    public StoreSearchCriteria withQuery(String value) {
        return new StoreSearchCriteria(value, district, category, certifications, sort);
    }

    public StoreSearchCriteria withDistrict(Optional<BusanDistrict> value) {
        return new StoreSearchCriteria(query, value, category, certifications, sort);
    }

    public StoreSearchCriteria withCategory(Optional<FoodType> value) {
        return new StoreSearchCriteria(query, district, value, certifications, sort);
    }

    public StoreSearchCriteria withCertifications(Set<Certification> value) {
        return new StoreSearchCriteria(query, district, category, value, sort);
    }

    public StoreSearchCriteria withSort(Sort value) {
        return new StoreSearchCriteria(query, district, category, certifications, value);
    }

    /** 검색어·필터가 하나도 없는지(필터 초기화 버튼 활성 여부). 정렬은 보지 않는다. */
    public boolean isUnfiltered() {
        return query.isEmpty() && district.isEmpty() && category.isEmpty() && certifications.isEmpty();
    }
}
