package org.example.rsis.domain.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreDomainTest {

    @Test
    void normalizesNamesForComparison() {
        assertEquals(StoreText.normalizeName("마파람 해물찜 해물탕 구서본점"), StoreText.normalizeName("마파람해물찜해물탕 구서본점"));
        assertEquals("cafe1층", StoreText.normalizeName("Café (1층)").replace("é", "e"));
        assertEquals("0519413669", StoreText.normalizePhone("051-941-3669"));
        assertEquals("가나…", StoreText.truncate("가나다라", 3));
    }

    @Test
    void findsDistrictByWholeWordOnly() {
        assertEquals(BusanDistrict.BUSANJIN, BusanDistrict.fromText("부산진구 서면로 12").orElseThrow());
        assertEquals(BusanDistrict.JUNG, BusanDistrict.fromText("부산광역시 중구 광복로").orElseThrow());
        assertEquals(BusanDistrict.GIJANG, BusanDistrict.fromCode("26710").orElseThrow());
        assertTrue(BusanDistrict.fromText("서울특별시 종로구").isEmpty());
        assertTrue(BusanDistrict.fromText(null).isEmpty());
    }

    @Test
    void classifiesFoodTypeFromNameAndMenu() {
        assertEquals(FoodType.KOREAN, FoodTypeClassifier.classify("몽실종가돼지국밥 감천문화마을 본점", "돼지국밥, 수육"));
        assertEquals(FoodType.JAPANESE, FoodTypeClassifier.classify("삼송초밥 부산남포동본점", "김초밥(후토마끼), 초밥 정식"));
        assertEquals(FoodType.CHINESE, FoodTypeClassifier.classify("산동완탕교자관", "가지요리, 마파두부"));
        assertEquals(FoodType.SNACK, FoodTypeClassifier.classify("신가네 호떡 김밥 떡볶이", "찹쌀호떡, 김밥"));
        assertEquals(FoodType.WESTERN, FoodTypeClassifier.classify("음주양식당오스테리아어부", "문어리조토, 카르보나라"));
        assertEquals(FoodType.KOREAN, FoodTypeClassifier.classify("할매재첩국", "재첩국, 재첩회"));
        assertEquals(FoodType.JAPANESE, FoodTypeClassifier.classify("톤쇼우", "로스가스, 가츠산도"));
        assertEquals(FoodType.DESSERT, FoodTypeClassifier.classify("무슈뱅상", "바게트, 크루아상"));
        assertEquals(FoodType.WESTERN, FoodTypeClassifier.classify("GAB148 Steak & Pasta", null));
        assertEquals(FoodType.ETC, FoodTypeClassifier.classify("가게", null));
    }
}
