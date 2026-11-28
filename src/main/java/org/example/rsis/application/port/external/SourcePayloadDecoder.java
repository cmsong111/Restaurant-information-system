package org.example.rsis.application.port.external;

import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;

import java.util.EnumMap;
import java.util.List;

/** 저장된 출처 원본({@code STORE_SOURCE_RECORD.normalized_payload})을 출처별 규칙으로 다시 레코드로 읽는다. */
public interface SourcePayloadDecoder {

    /** @throws DatagoRemoteErrorException 원본을 해석할 수 없을 때, {@link IllegalArgumentException} 등록되지 않은 출처 */
    ImportedStoreRecord decode(PublicDataSource source, String normalizedPayload);

    /** 등록된 출처 목록으로 만든다. 출처 등록은 {@code bootstrap} 한 곳에 둔다. */
    static SourcePayloadDecoder of(List<PublicDataProvider> providers) {
        var bySource = new EnumMap<PublicDataSource, PublicDataProvider>(PublicDataSource.class);
        providers.forEach(provider -> bySource.put(provider.source(), provider));
        return (source, payload) -> {
            PublicDataProvider provider = bySource.get(source);
            if (provider == null) {
                throw new IllegalArgumentException("등록되지 않은 출처입니다: " + source);
            }
            return provider.decode(payload);
        };
    }
}
