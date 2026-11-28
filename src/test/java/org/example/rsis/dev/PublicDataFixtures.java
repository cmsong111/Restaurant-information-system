package org.example.rsis.dev;

import org.example.rsis.application.port.external.DatagoResponseParser;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanKidsCardResponseParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * 테스트 리소스에 저장한 공공데이터 실측 응답 전체를 실제 파서로 읽는다. 동기화 서비스처럼 한 출처 안의 같은 키는 처음 것만 남긴다.
 *
 * <ul>
 *   <li>부산맛집정보 2026-11-27 · 539건 ({@link BusanFoodFixtures})</li>
 *   <li>구·군 모범음식점 2026-11-28 · 268건 → 키 241개</li>
 *   <li>아동급식카드 가맹점 2026-11-28 · 34,685건(gzip) → 음식점만 · 키 중복 제거</li>
 * </ul>
 */
public final class PublicDataFixtures {

    private PublicDataFixtures() {
    }

    public static List<ImportedStoreRecord> busanFood() throws IOException {
        return BusanFoodFixtures.loadAll();
    }

    public static List<ImportedStoreRecord> exemplary() throws IOException {
        var parser = new BusanExemplaryResponseParser();
        List<ImportedStoreRecord> all = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            all.addAll(parse(parser, "/datago/busan-exemplary/full/page-" + page + ".json", false).records());
        }
        return firstPerKey(all);
    }

    public static List<ImportedStoreRecord> kidsCard() throws IOException {
        var parser = new BusanKidsCardResponseParser();
        List<ImportedStoreRecord> all = new ArrayList<>();
        for (int page = 1; page <= 35; page++) {
            all.addAll(parse(parser, "/datago/busan-kids-card/full/page-" + page + ".json.gz", true).records());
        }
        return firstPerKey(all);
    }

    static ImportedStorePage parse(DatagoResponseParser parser, String resource, boolean gzip) throws IOException {
        try (InputStream raw = PublicDataFixtures.class.getResourceAsStream(resource)) {
            if (raw == null) {
                throw new IOException("리소스가 없습니다: " + resource);
            }
            InputStream in = gzip ? new GZIPInputStream(raw) : raw;
            return parser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static List<ImportedStoreRecord> firstPerKey(List<ImportedStoreRecord> records) {
        var byKey = new LinkedHashMap<String, ImportedStoreRecord>();
        records.forEach(r -> byKey.putIfAbsent(r.externalKey(), r));
        return new ArrayList<>(byKey.values());
    }
}
