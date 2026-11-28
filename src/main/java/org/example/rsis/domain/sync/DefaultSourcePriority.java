package org.example.rsis.domain.sync;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_EXEMPLARY;
import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_FOOD;
import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_KIDS_CARD;

/**
 * 코드에 둔 기본 출처 우선순위. 출처를 추가하면 이 표에 함께 등록한다(api.plan.md 기준 초안 · 실측 후 조정).
 *
 * <ul>
 *   <li>상호·업종·주소·전화: 정리가 잘 된 순서 — 부산맛집 → 모범음식점 → 아동급식카드 (착한가격은 모범음식점 다음에 넣을 예정)</li>
 *   <li>좌표: 부산맛집 → 모범음식점 → 아동급식카드</li>
 *   <li>이미지·소개·대표메뉴: 부산맛집 (→ 착한가격 예정)</li>
 *   <li>영업시간: 부산맛집 → 모범음식점 (착한가격 {@code bsnTime}을 맨 앞에 둘 예정)</li>
 * </ul>
 */
public final class DefaultSourcePriority implements SourcePriority {

    private final Map<StoreField, List<PublicDataSource>> table = new EnumMap<>(StoreField.class);

    public DefaultSourcePriority() {
        List<PublicDataSource> curated = List.of(BUSAN_FOOD, BUSAN_EXEMPLARY, BUSAN_KIDS_CARD);
        table.put(StoreField.NAME, curated);
        table.put(StoreField.CATEGORY, curated);
        table.put(StoreField.ADDRESS, curated);
        table.put(StoreField.PHONE, curated);
        table.put(StoreField.COORDINATES, List.of(BUSAN_FOOD, BUSAN_EXEMPLARY, BUSAN_KIDS_CARD));
        table.put(StoreField.IMAGE_URL, List.of(BUSAN_FOOD));
        table.put(StoreField.DESCRIPTION, List.of(BUSAN_FOOD));
        table.put(StoreField.REPRESENTATIVE_MENU, List.of(BUSAN_FOOD));
        table.put(StoreField.BUSINESS_HOURS, curated);
    }

    @Override
    public List<PublicDataSource> order(StoreField field) {
        return table.getOrDefault(field, List.of());
    }
}
