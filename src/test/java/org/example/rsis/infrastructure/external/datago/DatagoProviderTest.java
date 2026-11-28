package org.example.rsis.infrastructure.external.datago;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoResponseParser;
import org.example.rsis.application.port.external.PublicDataProvider;
import org.example.rsis.application.port.external.PublicDataProvider.FetchFailure;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 공통 HTTP 계층과 출처별 쿼리 이름·오류 분류. 실제 호출 대신 공식 호스트 요청을 MockWebServer로 돌린다. */
class DatagoProviderTest {

    private static final PublicDataProvider.PagingPolicy PAGING = new PublicDataProvider.PagingPolicy(1000, 50_000, true);
    private static final String KEY = "sample+/key=";

    private final MockWebServer server = new MockWebServer();
    private final List<HttpUrl> requested = new CopyOnWriteArrayList<>();
    private DatagoTransport transport;

    @BeforeEach
    void setUp() throws Exception {
        server.start();
        var local = server.url("/");
        var http = new OkHttpClient.Builder().callTimeout(Duration.ofSeconds(5)).addInterceptor(chain -> {
            var url = chain.request().url();
            requested.add(url);
            var rewritten = url.newBuilder().scheme(local.scheme()).host(local.host()).port(local.port()).build();
            return chain.proceed(chain.request().newBuilder().url(rewritten).build());
        }).build();
        transport = new DatagoTransport(http);
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void odcloudSpecUsesItsOwnParameterNamesAndEncodesTheKeyOnce() {
        server.enqueue(new MockResponse.Builder().body("{}").build());
        var provider = new DatagoProvider(PublicDataSource.BUSAN_EXEMPLARY, QuerySpec.ODCLOUD, PAGING,
                new StubParser(PublicDataSource.BUSAN_EXEMPLARY), transport);

        assertEquals(0, provider.page(KEY, 3, 1000).execute().records().size());

        HttpUrl url = requested.get(0);
        assertEquals("apis.data.go.kr", url.host());
        assertEquals(KEY, url.queryParameter("serviceKey"));
        assertEquals("3", url.queryParameter("page"));
        assertEquals("1000", url.queryParameter("perPage"));
        assertEquals("JSON", url.queryParameter("returnType"));
        assertEquals(null, url.queryParameter("pageNo"));
        assertEquals("https://apis.data.go.kr/6260000/BusanTblFnrstrnStusService/getTblFnrstrnStusInfo", provider.endpoint());
    }

    @Test
    void httpStatusesMapToFixedIssues() {
        var provider = new DatagoProvider(PublicDataSource.BUSAN_FOOD, QuerySpec.DATAGO, PAGING,
                new StubParser(PublicDataSource.BUSAN_FOOD), transport);
        server.enqueue(new MockResponse.Builder().code(403).body("echo " + KEY).build());
        server.enqueue(new MockResponse.Builder().code(302).addHeader("Location", "https://evil.example/").build());
        server.enqueue(new MockResponse.Builder().code(500).build());

        assertEquals(SyncIssue.ACCESS_DENIED, issueOf(provider));
        assertEquals(SyncIssue.HTTP_ERROR, issueOf(provider), "리다이렉트를 따라가지 않는다");
        assertEquals(SyncIssue.HTTP_ERROR, issueOf(provider));
        assertEquals(3, server.getRequestCount());
    }

    @Test
    void parserDecidesHowRemoteErrorsAreClassified() {
        server.enqueue(new MockResponse.Builder().body("{\"code\":-4}").build());
        var parser = new StubParser(PublicDataSource.BUSAN_FOOD) {
            @Override public ImportedStorePage parse(String body) {
                throw new DatagoRemoteErrorException(DatagoRemoteErrorException.Origin.SERVICE, "-4", "등록되지 않은 키");
            }

            @Override public SyncIssue classify(DatagoRemoteErrorException error) {
                return "-4".equals(error.code()) ? SyncIssue.UNREGISTERED_KEY : super.classify(error);
            }
        };
        var provider = new DatagoProvider(PublicDataSource.BUSAN_FOOD, QuerySpec.DATAGO, PAGING, parser, transport);

        assertEquals(SyncIssue.UNREGISTERED_KEY, issueOf(provider));
    }

    @Test
    void onlyOfficialHttpsGatewaysAreAllowed() {
        assertEquals("https://api.odcloud.kr/api/15102055/v1/x", DatagoTransport.requireOfficial("https://api.odcloud.kr/api/15102055/v1/x"));
        for (String bad : List.of("http://apis.data.go.kr/a", "https://example.com/a", "https://apis.data.go.kr:8443/a",
                "https://apis.data.go.kr/a?serviceKey=x", "https://user@apis.data.go.kr/a", "not a url")) {
            assertThrows(IllegalArgumentException.class, () -> DatagoTransport.requireOfficial(bad), bad);
        }
    }

    @Test
    void providerRejectsParserForAnotherSource() {
        assertThrows(IllegalArgumentException.class, () -> new DatagoProvider(PublicDataSource.BUSAN_FOOD, QuerySpec.DATAGO,
                PAGING, new StubParser(PublicDataSource.BUSAN_EXEMPLARY), transport));
    }

    private static SyncIssue issueOf(PublicDataProvider provider) {
        return assertThrows(FetchFailure.class, () -> provider.page(KEY, 1, 10).execute()).issue();
    }

    private static class StubParser implements DatagoResponseParser {
        private final PublicDataSource source;

        StubParser(PublicDataSource source) {
            this.source = source;
        }

        @Override public PublicDataSource source() { return source; }

        @Override public ImportedStorePage parse(String body) {
            return new ImportedStorePage(1, 0, 0, List.of());
        }

        @Override public org.example.rsis.domain.sync.ImportedStoreRecord parseItem(String payload) {
            throw new UnsupportedOperationException();
        }
    }
}
