package org.example.rsis.domain.sync;

import org.example.rsis.domain.store.BusanDistrict;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_EXEMPLARY;
import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_FOOD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreMatcherTest {

    private static final Optional<BusanDistrict> HAEUNDAE = BusanDistrict.fromCode("26350");

    private static StoreMatcher.Candidate store(long id, String name, String phone, String road, Set<PublicDataSource> linked) {
        return new StoreMatcher.Candidate(id, name, phone, road, HAEUNDAE, SyncRecords.point("35.1630000", "129.1630000"), linked);
    }

    private static ImportedStoreRecord exemplary(String name, String phone, String road) {
        return SyncRecords.with(SyncRecords.record(BUSAN_EXEMPLARY, "E-" + name, name), phone, road, Optional.empty());
    }

    @Test
    void sameNameAndPhoneLinksAutomatically() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", "051-111-2222", "부산광역시 해운대구 구남로 10", Set.of(BUSAN_FOOD))));

        var result = matcher.match(exemplary("해운대국밥", "(051) 111-2222", "해운대구 다른로 99"));

        assertEquals(StoreMatcher.Kind.LINK, result.kind());
        assertEquals(Optional.of(1L), result.storeId());
        assertEquals(Optional.of(new BigDecimal("95.00")), result.confidence());
    }

    @Test
    void sameNameAndRoadNumberLinksEvenWithDifferentSpacing() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", null, "부산광역시 해운대구 구남로 10", Set.of(BUSAN_FOOD))));

        assertEquals(StoreMatcher.Kind.LINK, matcher.match(exemplary("해운대 국밥", null, "해운대구 구남로10")).kind());
    }

    @Test
    void sameNameWithinFiftyMetersLinks() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", null, null, Set.of(BUSAN_FOOD))));
        var near = SyncRecords.with(SyncRecords.record(BUSAN_EXEMPLARY, "E1", "해운대 국밥"), null, null,
                SyncRecords.point("35.1632000", "129.1631000"));

        var result = matcher.match(near);

        assertEquals(StoreMatcher.Kind.LINK, result.kind());
        assertEquals(Optional.of(new BigDecimal("90.00")), result.confidence());
    }

    @Test
    void sameNameOnlyGoesToReview() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", "051-999-0000", "부산광역시 해운대구 구남로 10", Set.of(BUSAN_FOOD))));

        assertEquals(StoreMatcher.Kind.REVIEW, matcher.match(exemplary("해운대 국밥", "051-111-2222", "해운대구 중동로 3")).kind());
    }

    @Test
    void branchNameWithSameRoadGoesToReview() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", null, "부산광역시 해운대구 구남로 10", Set.of(BUSAN_FOOD))));

        assertEquals(StoreMatcher.Kind.REVIEW, matcher.match(exemplary("해운대 국밥 본점", null, "구남로 10")).kind());
    }

    @Test
    void twoAutomaticCandidatesAreAmbiguous() {
        var matcher = new StoreMatcher(List.of(
                store(1, "해운대 국밥", "051-111-2222", null, Set.of(BUSAN_FOOD)),
                store(2, "해운대 국밥", "051-111-2222", null, Set.of(BUSAN_FOOD))));

        assertEquals(StoreMatcher.Kind.REVIEW, matcher.match(exemplary("해운대 국밥", "051-111-2222", null)).kind());
    }

    @Test
    void storeAlreadyLinkedToSameSourceIsNotACandidate() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", "051-111-2222", null, Set.of(BUSAN_EXEMPLARY))));

        assertEquals(StoreMatcher.Result.NONE, matcher.match(exemplary("해운대 국밥", "051-111-2222", null)));
    }

    @Test
    void linkingInTheSameRunBlocksTheNextRecordOfThatSource() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", "051-111-2222", null, Set.of(BUSAN_FOOD))));
        matcher.link(1, BUSAN_EXEMPLARY);

        assertEquals(StoreMatcher.Kind.NONE, matcher.match(exemplary("해운대 국밥", "051-111-2222", null)).kind());
    }

    @Test
    void unrelatedStoreDoesNotMatch() {
        var matcher = new StoreMatcher(List.of(store(1, "해운대 국밥", "051-111-2222", "구남로 10", Set.of(BUSAN_FOOD))));

        assertEquals(StoreMatcher.Result.NONE, matcher.match(exemplary("광안리 횟집", "051-333-4444", "광안해변로 5")));
    }

    @Test
    void keysNormalizeLocalPhoneAndRoadNumbers() {
        assertEquals("0517412345", StoreMatcher.phoneKey("741-2345"));
        assertEquals("", StoreMatcher.phoneKey("114"));
        assertEquals("구남로 10-2", StoreMatcher.roadKey("부산광역시 해운대구 구남로10-2 (우동)"));
        assertEquals("", StoreMatcher.roadKey("해운대구 우동 123"));
        assertTrue(StoreMatcher.distanceMeters(SyncRecords.point("35.1630000", "129.1630000").get(),
                SyncRecords.point("35.1640000", "129.1630000").get()) > 100);
    }
}
