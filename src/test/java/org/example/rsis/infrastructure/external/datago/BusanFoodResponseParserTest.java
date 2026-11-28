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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BusanFoodResponseParserTest {

    private final BusanFoodResponseParser parser = new BusanFoodResponseParser();

    @Test
    void mapsMeasuredSuccessPage() throws IOException {
        ImportedStorePage page = parser.parse(resource("page-3-items.json"));

        assertEquals(539, page.totalCount());
        assertEquals(3, page.records().size());
        ImportedStoreRecord first = page.records().get(0);
        assertEquals(PublicDataSource.BUSAN_FOOD, first.source());
        assertEquals("70", first.externalKey());
        assertEquals("만드리곤드레밥", first.name());
        assertEquals("강서구 공항앞길 85번길 13", first.roadAddress());
        assertEquals(BusanDistrict.GANGSEO, first.district().orElseThrow());
        assertEquals(new BigDecimal("35.1773870"), first.coordinates().orElseThrow().latitude());
        assertEquals("051-941-3669", first.phone());
        assertTrue(first.imageUrl().startsWith("https://www.visitbusan.net/"));
        assertEquals(FoodType.KOREAN, first.category());
        assertEquals(64, first.contentHash().length());
    }

    @Test
    void emptySuccessPageIsNotAnError() throws IOException {
        ImportedStorePage page = parser.parse(resource("empty-page.json"));

        assertTrue(page.records().isEmpty());
        assertEquals(50, page.pageNo());
        assertEquals(539, page.totalCount());
    }

    @Test
    void gatewayJsonErrorIsReportedWithReasonCode() throws IOException {
        var error = assertThrows(DatagoRemoteErrorException.class, () -> parser.parse(resource("gateway-error-403.json")));

        assertEquals(Origin.GATEWAY, error.origin());
        assertEquals("30", error.code());
        assertTrue(error.isAuthenticationProblem());
    }

    @Test
    void gatewayXmlErrorIsReportedWithReasonCode() throws IOException {
        var error = assertThrows(DatagoRemoteErrorException.class, () -> parser.parse(resource("gateway-error.xml")));

        assertEquals(Origin.GATEWAY, error.origin());
        assertEquals("22", error.code());
        assertTrue(error.isQuotaExceeded());
    }

    @Test
    void serviceErrorCodeAndBrokenBodiesAreDistinguished() throws IOException {
        String serviceError = resource("empty-page.json").replace("\"code\":\"00\"", "\"code\":\"99\"");
        assertEquals(Origin.SERVICE, assertThrows(DatagoRemoteErrorException.class, () -> parser.parse(serviceError)).origin());
        assertEquals(Origin.MALFORMED, assertThrows(DatagoRemoteErrorException.class, () -> parser.parse("{\"other\":{}}")).origin());
        assertEquals(Origin.MALFORMED, assertThrows(DatagoRemoteErrorException.class, () -> parser.parse("not json")).origin());
        assertEquals(Origin.MALFORMED, assertThrows(DatagoRemoteErrorException.class, () -> parser.parse("  ")).origin());
    }

    @Test
    void missingCoordinatesAndPlaceFallBackSafely() throws IOException {
        String body = resource("page-3-items.json")
                .replaceFirst("\"LAT\":35\\.177387", "\"LAT\":\"\"")
                .replaceFirst("\"PLACE\":\"만드리곤드레밥\"", "\"PLACE\":\"\"");
        ImportedStoreRecord first = parser.parse(body).records().get(0);

        assertTrue(first.coordinates().isEmpty(), "위·경도 중 하나라도 없으면 좌표를 저장하지 않는다");
        assertEquals("만드리곤드레밥", first.name(), "PLACE가 비면 MAIN_TITLE을 쓴다");
    }

    @Test
    void contentHashIgnoresKeyOrderButDetectsValueChanges() throws IOException {
        String body = resource("page-3-items.json");
        String original = parser.parse(body).records().get(0).contentHash();
        String reordered = parser.parse(body.replaceFirst("\"UC_SEQ\":70,\"MAIN_TITLE\":\"만드리곤드레밥\",",
                "\"MAIN_TITLE\":\"만드리곤드레밥\",\"UC_SEQ\":70,")).records().get(0).contentHash();
        String changed = parser.parse(body.replaceFirst("051-941-3669", "051-941-0000")).records().get(0).contentHash();

        assertEquals(original, reordered);
        assertNotEquals(original, changed);
    }

    @Test
    void fullMeasuredDatasetParsesWithUniqueKeysAndKnownDistricts() throws IOException {
        List<ImportedStoreRecord> all = new ArrayList<>();
        for (int p = 1; p <= 6; p++) {
            all.addAll(parser.parse(resource("full/page-" + p + ".json")).records());
        }

        assertEquals(539, all.size());
        assertEquals(539, new HashSet<>(all.stream().map(ImportedStoreRecord::externalKey).toList()).size());
        assertTrue(all.stream().allMatch(r -> r.district().isPresent()), "모든 항목의 구·군을 알아낼 수 있어야 한다");
        assertEquals(538, all.stream().filter(r -> r.coordinates().isPresent()).count(), "위·경도가 같은 값으로 들어온 1건(UC_SEQ 1630)은 버린다");
        assertFalse(all.stream().allMatch(r -> r.category() == FoodType.ETC), "업종 추정이 동작해야 한다");
    }

    static String resource(String name) throws IOException {
        try (InputStream in = BusanFoodResponseParserTest.class.getResourceAsStream("/datago/busan-food/" + name)) {
            if (in == null) {
                throw new IOException("리소스가 없습니다: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
