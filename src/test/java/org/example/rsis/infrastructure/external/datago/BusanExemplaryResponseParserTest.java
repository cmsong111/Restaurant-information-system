package org.example.rsis.infrastructure.external.datago;

import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoRemoteErrorException.Origin;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BusanExemplaryResponseParserTest {

    private final BusanExemplaryResponseParser parser = new BusanExemplaryResponseParser();

    @Test
    void mapsMeasuredPageWithStringNumbers() throws IOException {
        ImportedStorePage page = parser.parse(resource("full/page-1.json"));

        assertEquals(1, page.pageNo());
        assertEquals(100, page.numOfRows());
        assertEquals(268, page.totalCount());
        assertEquals(100, page.records().size());
        ImportedStoreRecord first = page.records().get(0);
        assertEquals(PublicDataSource.BUSAN_EXEMPLARY, first.source());
        assertEquals("해운대소문난삼계탕", first.name());
        assertEquals("부산광역시 해운대구 중동2로 6 (중동, 외1필지 1층)", first.roadAddress());
        assertEquals("부산광역시 해운대구 중동 1394-39", first.jibunAddress());
        assertEquals(BusanDistrict.HAEUNDAE, first.district().orElseThrow());
        assertEquals("051-741-4545", first.phone());
        assertEquals("탕류", first.representativeMenu());
        assertEquals(new BigDecimal("35.1626103"), first.coordinates().orElseThrow().latitude());
        assertEquals(FoodType.KOREAN, first.category());
        assertEquals(Optional.of(Instant.parse("2025-12-04T15:00:00Z")), first.sourceUpdatedAt(), "dataDay는 서울 자정 기준");
        assertTrue(first.externalKey().startsWith("ex-"));
        assertEquals(27, first.externalKey().length());
        assertEquals(64, first.contentHash().length());
    }

    @Test
    void fullDatasetCollapsesRepeatedDongguListingsToOneKeyEach() throws IOException {
        List<ImportedStoreRecord> all = new ArrayList<>();
        for (int p = 1; p <= 3; p++) {
            ImportedStorePage page = parser.parse(resource("full/page-" + p + ".json"));
            assertEquals(p, page.pageNo());
            all.addAll(page.records());
        }
        Set<String> keys = new HashSet<>();
        all.forEach(r -> keys.add(r.externalKey()));

        assertEquals(268, all.size());
        assertTrue(keys.size() < all.size(), "동구 반복 항목은 같은 키가 된다");
        long gogung = all.stream().filter(r -> r.name().equals("고궁삼계탕")).map(ImportedStoreRecord::externalKey).distinct().count();
        assertEquals(1, gogung, "주소 표기가 달라도 같은 가게는 키 1개");
        assertTrue(all.stream().allMatch(r -> r.district().isPresent()), "구·군은 모두 해석된다");
        assertTrue(all.stream().allMatch(r -> r.coordinates().isPresent()));
        assertTrue(all.stream().noneMatch(r -> r.category() == FoodType.ETC && r.name().contains("횟집")));
    }

    @Test
    void storedPayloadDecodesToTheSameRecord() throws IOException {
        for (ImportedStoreRecord record : parser.parse(resource("full/page-2.json")).records()) {
            assertEquals(record, parser.parseItem(record.normalizedPayload()));
        }
        assertEquals("INVALID_PAYLOAD", assertThrows(DatagoRemoteErrorException.class, () -> parser.parseItem("[]")).code());
    }

    @Test
    void keyIgnoresCityPrefixDongSuffixAndSpacing() {
        var district = Optional.of(BusanDistrict.DONG);
        String a = BusanExemplaryResponseParser.externalKey("고궁 삼계탕", district, "부산 동구 중앙대로180번길 12-10", null);
        String b = BusanExemplaryResponseParser.externalKey("고궁삼계탕", district, "부산광역시 동구 중앙대로180번길12-10 (초량동)", null);
        String other = BusanExemplaryResponseParser.externalKey("고궁삼계탕", district, "부산광역시 동구 중앙대로 99", null);

        assertEquals(a, b);
        assertNotEquals(a, other);
        assertEquals(BusanExemplaryResponseParser.externalKey("가게", district, null, "부산 동구 범일동 1 - 2"),
                BusanExemplaryResponseParser.externalKey("가게", district, null, "부산동구범일동1-2"), "도로명이 없으면 지번");
    }

    @Test
    void categoryUsesSourceConditionThenSectorThenKeywords() {
        assertEquals(FoodType.CHINESE, BusanExemplaryResponseParser.category("중국식", "일반음식점", "홍성방", null));
        assertEquals(FoodType.JAPANESE, BusanExemplaryResponseParser.category(null, "일식", "가게", null));
        assertEquals(FoodType.WESTERN, BusanExemplaryResponseParser.category("경양식", null, "가게", null));
        assertEquals(FoodType.KOREAN, BusanExemplaryResponseParser.category("회집", null, "가게", null));
        assertEquals(FoodType.SNACK, BusanExemplaryResponseParser.category("기타", null, "엄마 떡볶이", null),
                "기타면 상호·메뉴로 추정");
    }

    @Test
    void singleItemObjectAndEmptyItemsAreAccepted() {
        String single = page("{\"item\":" + item("한 곳 식당", "35.1", "129.0") + "}", 1);
        assertEquals(1, parser.parse(single).records().size());

        ImportedStorePage empty = parser.parse(page("\"\"", 0));
        assertTrue(empty.records().isEmpty());
        assertEquals(0, empty.totalCount());
    }

    @Test
    void coordinatesOutsideBusanAreDropped() {
        var record = parser.parse(page("{\"item\":[" + item("먼 식당", "37.5", "127.0") + "]}", 1)).records().get(0);

        assertTrue(record.coordinates().isEmpty());
    }

    @Test
    void serviceErrorAndMalformedResponsesAreDistinguished() {
        var service = assertThrows(DatagoRemoteErrorException.class, () -> parser.parse(
                "{\"response\":{\"header\":{\"resultCode\":\"03\",\"resultMsg\":\"NODATA_ERROR\"}}}"));
        assertEquals(Origin.SERVICE, service.origin());
        assertEquals("03", service.code());

        var malformed = assertThrows(DatagoRemoteErrorException.class, () -> parser.parse("{\"other\":{}}"));
        assertEquals(Origin.MALFORMED, malformed.origin());

        var badItems = assertThrows(DatagoRemoteErrorException.class, () -> parser.parse(page("{\"item\":\"x\"}", 1)));
        assertEquals("INVALID_ITEMS", badItems.code());

        var noName = assertThrows(DatagoRemoteErrorException.class, () -> parser.parse(page("{\"item\":[{\"addrRoad\":\"중앙대로 1\"}]}", 1)));
        assertEquals("MISSING_NAME", noName.code());
    }

    private static String page(String items, int total) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_CODE"},
                "body":{"totalCount":"%d","items":%s,"pageNo":"1","numOfRows":"100"}}}""".formatted(total, items);
    }

    private static String item(String name, String lat, String lng) {
        return """
                {"bsnsSector":"일반음식점","bsnsCond":"한식","bsnsNm":"%s","addrRoad":"부산광역시 중구 중앙대로 1",
                "addrJibun":"부산광역시 중구 중앙동 1","menu":"백반","tel":"051-000-0000","gugun":"중구",
                "dataDay":"2025-12-05","lat":"%s","lng":"%s"}""".formatted(name, lat, lng);
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = BusanExemplaryResponseParserTest.class.getResourceAsStream("/datago/busan-exemplary/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
