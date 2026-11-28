package org.example.rsis.domain.store;

import org.example.rsis.domain.sync.PublicDataSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/**
 * 음식점에 연결된 공공데이터 출처 레코드({@code STORE_SOURCE_RECORD}) 한 건의 표시용 요약. 원천 payload는 담지 않는다.
 *
 * @param source 코드에 등록된 출처. 지금은 없는 출처 코드가 DB에 남아 있으면 빈 값
 */
public record SourceLink(
        String sourceCode,
        Optional<PublicDataSource> source,
        String externalKey,
        String matchStatus,
        Optional<BigDecimal> matchConfidence,
        Instant lastSeenAt,
        boolean missing) {

    public static Optional<PublicDataSource> sourceOf(String sourceCode) {
        for (PublicDataSource s : PublicDataSource.values()) {
            if (s.sourceCode().equals(sourceCode)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    /** "부산맛집정보 (15063472)". */
    public String label() {
        return source.map(s -> s.displayName() + " (" + s.datasetId() + ")").orElse(sourceCode);
    }
}
