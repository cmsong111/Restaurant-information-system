package org.example.rsis.infrastructure.external.datago;

import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoRemoteErrorException.Origin;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BusanKidsCardResponseParserTest {

    private final BusanKidsCardResponseParser parser = new BusanKidsCardResponseParser();

    @Test
    void measuredPageSkipsNonRestaurantsAndCountsThem() throws IOException {
        ImportedStorePage page = parser.parse(resource(1));

        assertEquals(1, page.pageNo());
        assertEquals(1000, page.numOfRows());
        assertEquals(34685, page.totalCount());
        assertEquals(1000, page.itemCount(), "반영 대상 + 걸러 낸 항목 = 응답 건수");
        assertTrue(page.skipped() > 0, "편의점 등 비음식점은 건너뛴다");
        assertTrue(page.records().stream().noneMatch(r -> r.name().contains("GS)25") || r.name().contains("세븐일레븐")));
        ImportedStoreRecord any = page.records().get(0);
        assertEquals(PublicDataSource.BUSAN_KIDS_CARD, any.source());
        assertTrue(any.externalKey().startsWith("kc-"));
        assertTrue(page.records().stream().allMatch(r -> r.district().isPresent()));
        assertTrue(page.records().stream().allMatch(r -> r.coordinates().map(p -> p.inBusan()).orElse(true)));
    }

    @Test
    void mapsFieldsAndFormatsPhone() {
        var page = parser.parse("""
                {"page":1,"perPage":10,"totalCount":2,"currentCount":2,"matchCount":2,"data":[
                {"가맹점명칭":"테스트 국밥","도로명주소":"부산 해운대구 구남로 10 (우동)","지번주소":"부산 해운대구 우동 1",
                 "전화번호":"051-111-2222","업종":"한식","위도":"35.163","경도":"129.163","가맹점기준일자":"2024-01-02"},
                {"가맹점명칭":"(GS)25테스트점","도로명주소":"부산 사하구 낙동남로 1","지번주소":"","전화번호":"",
                 "업종":"일반대중음식","위도":"","경도":"","가맹점기준일자":"2024-01-02"}]}""");

        assertEquals(1, page.records().size());
        assertEquals(1, page.skipped());
        var record = page.records().get(0);
        assertEquals("테스트 국밥", record.name());
        assertEquals(BusanDistrict.HAEUNDAE, record.district().orElseThrow());
        assertEquals("051-111-2222", record.phone());
        assertEquals(FoodType.KOREAN, record.category());
        assertEquals(new BigDecimal("35.1630000"), record.coordinates().orElseThrow().latitude());
        assertEquals(record, parser.parseItem(record.normalizedPayload()), "저장한 원본으로 같은 레코드를 다시 만든다");
    }

    @Test
    void odcloudErrorsAreServiceErrorsWithTheirOwnCodes() {
        var error = assertThrows(DatagoRemoteErrorException.class,
                () -> parser.parse("{\"code\":-4,\"msg\":\"등록되지 않은 인증키 입니다.\"}"));

        assertEquals(Origin.SERVICE, error.origin());
        assertEquals("-4", error.code());
        assertEquals(SyncIssue.UNREGISTERED_KEY, parser.classify(error));
        assertEquals(SyncIssue.REMOTE_ERROR, parser.classify(new DatagoRemoteErrorException(Origin.SERVICE, "-99", "x")));
        assertEquals(SyncIssue.QUOTA, parser.classify(new DatagoRemoteErrorException(Origin.GATEWAY, "22", "x")));
    }

    @Test
    void emptyDataPageIsNotAnError() {
        var page = parser.parse("{\"page\":36,\"perPage\":1000,\"totalCount\":34685,\"currentCount\":0,\"matchCount\":34685,\"data\":[]}");

        assertTrue(page.records().isEmpty());
        assertEquals(0, page.skipped());
        assertFalse(page.totalCount() == 0);
    }

    private static String resource(int page) throws IOException {
        try (InputStream raw = BusanKidsCardResponseParserTest.class.getResourceAsStream("/datago/busan-kids-card/full/page-" + page + ".json.gz");
             InputStream in = new GZIPInputStream(raw)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
