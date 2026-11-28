package org.example.rsis.domain.sync;

import org.example.rsis.domain.store.OverrideField;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_EXEMPLARY;
import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_FOOD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreValueResolverTest {

    private final StoreValueResolver resolver = new StoreValueResolver(new DefaultSourcePriority());
    private final ImportedStoreRecord food = SyncRecords.withValues(
            SyncRecords.record(BUSAN_FOOD, "1", "해운대 국밥"), "051-111-2222", "10:00-20:00", "https://example.com/a.jpg");
    private final ImportedStoreRecord exemplary = SyncRecords.asSource(food, BUSAN_EXEMPLARY, "E1");

    @Test
    void onlySourceWritesEveryValueItHas() {
        Set<StoreField> write = resolver.fieldsToWrite(food, Set.of(), Set.of(), Set.of(BUSAN_FOOD));

        assertTrue(write.containsAll(EnumSet.of(StoreField.NAME, StoreField.ADDRESS, StoreField.PHONE,
                StoreField.BUSINESS_HOURS, StoreField.IMAGE_URL, StoreField.CATEGORY)));
        assertFalse(write.contains(StoreField.COORDINATES), "출처에 값이 없으면 기존 값을 지우지 않는다");
        assertFalse(write.contains(StoreField.DESCRIPTION));
    }

    @Test
    void lowerPrioritySourceOnlyFillsBlanks() {
        Set<StoreField> write = resolver.fieldsToWrite(exemplary, EnumSet.of(StoreField.BUSINESS_HOURS), Set.of(),
                Set.of(BUSAN_FOOD, BUSAN_EXEMPLARY));

        assertEquals(EnumSet.of(StoreField.BUSINESS_HOURS), write,
                "부산맛집이 연결된 음식점에서 모범음식점은 빈 영업시간만 채운다");
    }

    @Test
    void higherPrioritySourceOverwritesValuesFromLowerSource() {
        Set<StoreField> write = resolver.fieldsToWrite(food, Set.of(), Set.of(), Set.of(BUSAN_FOOD, BUSAN_EXEMPLARY));

        assertTrue(write.contains(StoreField.NAME));
        assertTrue(write.contains(StoreField.PHONE));
    }

    @Test
    void sourceMissingFromPriorityTableOnlyFillsBlanks() {
        SourcePriority onlyFood = field -> java.util.List.of(BUSAN_FOOD);
        var custom = new StoreValueResolver(onlyFood);

        assertTrue(custom.fieldsToWrite(exemplary, Set.of(), Set.of(), Set.of(BUSAN_FOOD, BUSAN_EXEMPLARY)).isEmpty());
        assertEquals(EnumSet.of(StoreField.PHONE),
                custom.fieldsToWrite(exemplary, EnumSet.of(StoreField.PHONE), Set.of(), Set.of(BUSAN_FOOD, BUSAN_EXEMPLARY)));
    }

    @Test
    void adminOverrideWinsOverEverySource() {
        Set<StoreField> write = resolver.fieldsToWrite(food, EnumSet.of(StoreField.PHONE),
                EnumSet.of(OverrideField.PHONE, OverrideField.IMAGE_URL), Set.of(BUSAN_FOOD));

        assertFalse(write.contains(StoreField.PHONE));
        assertFalse(write.contains(StoreField.IMAGE_URL));
        assertTrue(write.contains(StoreField.BUSINESS_HOURS));
    }
}
