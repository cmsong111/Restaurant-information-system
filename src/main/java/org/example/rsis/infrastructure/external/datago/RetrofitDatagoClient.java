package org.example.rsis.infrastructure.external.datago;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoResponseParser;
import org.example.rsis.application.port.external.PublicDataClient;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import retrofit2.Call;
import retrofit2.Retrofit;
import retrofit2.http.GET;
import retrofit2.http.Query;
import retrofit2.http.Streaming;
import retrofit2.http.Url;

import java.io.IOException;
import java.io.InterruptedIOException;

/** 쿼리는 Retrofit이 인코딩하고, 외부 응답은 고정 오류 분류로 바꿔 호출자에게 전달한다. */
public final class RetrofitDatagoClient implements PublicDataClient {
    private static final String OFFICIAL_HOST = "apis.data.go.kr";
    private static final long MAX_RESPONSE_BYTES = 8L * 1024 * 1024;

    public interface Api {
        @Streaming @GET
        Call<ResponseBody> page(@Url String url, @Query("serviceKey") String key, @Query("pageNo") int number,
                                @Query("numOfRows") int size, @Query("resultType") String format);
    }

    private final Api api;
    private final DatagoResponseParser parser;

    public RetrofitDatagoClient(OkHttpClient http, DatagoResponseParser parser) {
        this.parser = parser;
        api = new Retrofit.Builder().baseUrl("https://" + OFFICIAL_HOST + "/")
                .client(http.newBuilder().followRedirects(false).followSslRedirects(false).build())
                .build().create(Api.class);
    }

    @Override
    public String endpoint(PublicDataSource source) {
        if (source != parser.source()) {
            throw new IllegalArgumentException("등록된 공공데이터 출처가 아닙니다.");
        }
        HttpUrl url = HttpUrl.get(source.apiBaseUrl() + "/" + source.operationPath());
        if (!url.isHttps() || !OFFICIAL_HOST.equals(url.host()) || url.port() != 443
                || url.query() != null || url.fragment() != null || !url.username().isEmpty() || !url.password().isEmpty()) {
            throw new IllegalArgumentException("공식 공공데이터 게이트웨이 주소가 아닙니다.");
        }
        return url.toString();
    }

    @Override
    public PageCall page(PublicDataSource source, String token, int page, int size) {
        var call = api.page(endpoint(source), token, page, size, "json");
        return new PageCall() {
            @Override public ImportedStorePage execute() { return fetch(call); }
            @Override public void cancel() { call.cancel(); }
        };
    }

    private ImportedStorePage fetch(Call<ResponseBody> call) {
        try {
            var response = call.execute();
            if (!response.isSuccessful()) {
                try (var ignored = response.errorBody()) {
                    throw new FetchFailure(switch (response.code()) {
                        case 401, 403 -> SyncIssue.ACCESS_DENIED;
                        case 429 -> SyncIssue.HTTP_429;
                        default -> SyncIssue.HTTP_ERROR;
                    });
                }
            }
            try (var body = response.body()) {
                if (body == null || body.source().request(MAX_RESPONSE_BYTES + 1)) {
                    throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
                }
                return parser.parse(body.string());
            }
        } catch (DatagoRemoteErrorException e) {
            throw new FetchFailure(classify(e));
        } catch (InterruptedIOException e) {
            throw new FetchFailure(SyncIssue.TIMEOUT);
        } catch (IOException e) {
            throw new FetchFailure(SyncIssue.NETWORK);
        }
    }

    private static SyncIssue classify(DatagoRemoteErrorException error) {
        return switch (error.origin()) {
            case MALFORMED -> SyncIssue.INVALID_RESPONSE;
            case SERVICE -> SyncIssue.REMOTE_ERROR;
            case GATEWAY -> switch (error.code()) {
                case "20" -> SyncIssue.ACCESS_DENIED;
                case "22" -> SyncIssue.QUOTA;
                case "30" -> SyncIssue.UNREGISTERED_KEY;
                case "31" -> SyncIssue.EXPIRED_KEY;
                default -> SyncIssue.REMOTE_ERROR;
            };
        };
    }
}
