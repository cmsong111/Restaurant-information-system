package org.example.rsis.infrastructure.external.datago;

import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoResponseParser;
import org.example.rsis.application.port.external.PublicDataProvider;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;

import java.util.Objects;

/**
 * 공공데이터포털 계열 출처의 기본 구현: 출처 스펙({@link PublicDataSource}) + 쿼리 이름({@link QuerySpec}) +
 * 파서({@link DatagoResponseParser}) + 공통 HTTP({@link DatagoTransport})를 조합한다. 출처마다 {@code bootstrap}에서 하나씩 만든다.
 */
public final class DatagoProvider implements PublicDataProvider {

    private final PublicDataSource source;
    private final QuerySpec query;
    private final PagingPolicy paging;
    private final DatagoResponseParser parser;
    private final DatagoTransport transport;
    private final String endpoint;

    public DatagoProvider(PublicDataSource source, QuerySpec query, PagingPolicy paging,
                          DatagoResponseParser parser, DatagoTransport transport) {
        if (parser.source() != source) {
            throw new IllegalArgumentException("파서 출처가 다릅니다: " + parser.source() + " / " + source);
        }
        this.source = source;
        this.query = Objects.requireNonNull(query, "query");
        this.paging = Objects.requireNonNull(paging, "paging");
        this.parser = parser;
        this.transport = Objects.requireNonNull(transport, "transport");
        this.endpoint = DatagoTransport.requireOfficial(source.apiBaseUrl() + "/" + source.operationPath());
    }

    @Override public PublicDataSource source() { return source; }
    @Override public PagingPolicy paging() { return paging; }
    @Override public String endpoint() { return endpoint; }

    @Override
    public PageCall page(String token, int page, int size) {
        var call = transport.get(endpoint, query.build(token, page, size));
        return new PageCall() {
            @Override
            public ImportedStorePage execute() {
                String body = call.execute();
                try {
                    return parser.parse(body);
                } catch (DatagoRemoteErrorException e) {
                    throw new FetchFailure(parser.classify(e));
                }
            }

            @Override
            public void cancel() {
                call.cancel();
            }
        };
    }

    @Override
    public ImportedStoreRecord decode(String normalizedPayload) {
        return parser.parseItem(normalizedPayload);
    }

    @Override
    public String toString() {
        return "DatagoProvider[" + source + "]";
    }
}
