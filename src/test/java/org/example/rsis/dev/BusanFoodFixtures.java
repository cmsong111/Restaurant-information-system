package org.example.rsis.dev;

import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 테스트 리소스의 부산맛집정보 2026-11-27 실측 응답(539건, 6페이지)을 실제 파서로 읽는다.
 * 초기 데이터 생성기·통합 테스트·화면 미리보기가 같은 입력을 쓰게 한다.
 */
public final class BusanFoodFixtures {

    static final String RESOURCE_DIR = "/datago/busan-food/full/";
    static final int PAGES = 6;

    private BusanFoodFixtures() {
    }

    public static List<ImportedStoreRecord> loadAll() throws IOException {
        var parser = new BusanFoodResponseParser();
        List<ImportedStoreRecord> records = new ArrayList<>();
        for (int page = 1; page <= PAGES; page++) {
            records.addAll(parser.parse(read(RESOURCE_DIR + "page-" + page + ".json")).records());
        }
        return records;
    }

    static String read(String resource) throws IOException {
        try (InputStream in = BusanFoodFixtures.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("리소스가 없습니다: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
