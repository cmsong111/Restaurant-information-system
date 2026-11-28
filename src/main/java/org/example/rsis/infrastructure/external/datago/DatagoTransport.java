package org.example.rsis.infrastructure.external.datago;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import org.example.rsis.application.port.external.PublicDataProvider.FetchFailure;
import org.example.rsis.domain.sync.SyncIssue;
import retrofit2.Call;
import retrofit2.Retrofit;
import retrofit2.http.GET;
import retrofit2.http.QueryMap;
import retrofit2.http.Streaming;
import retrofit2.http.Url;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Map;
import java.util.Set;

/**
 * 공공데이터 출처가 함께 쓰는 HTTP 계층. 출처와 무관한 규칙만 둔다.
 *
 * <ul>
 *   <li>공식 게이트웨이 호스트만 허용: HTTPS·443, 쿼리·프래그먼트·사용자 정보 없는 주소</li>
 *   <li>리다이렉트를 따라가지 않는다(키가 다른 호스트로 넘어가지 않게)</li>
 *   <li>응답 본문 8MB 상한, HTTP 상태·I/O 오류는 고정 분류({@link SyncIssue})로만 알린다</li>
 * </ul>
 */
public final class DatagoTransport {

    static final Set<String> ALLOWED_HOSTS = Set.of("apis.data.go.kr", "api.odcloud.kr");
    private static final long MAX_RESPONSE_BYTES = 8L * 1024 * 1024;

    interface Api {
        @Streaming @GET
        Call<ResponseBody> get(@Url String url, @QueryMap Map<String, String> query);
    }

    /** 실행 전 요청. 본문 문자열을 돌려준다. */
    public interface BodyCall {
        String execute();
        void cancel();
    }

    private final Api api;

    public DatagoTransport(OkHttpClient http) {
        api = new Retrofit.Builder().baseUrl("https://apis.data.go.kr/")
                .client(http.newBuilder().followRedirects(false).followSslRedirects(false).build())
                .build().create(Api.class);
    }

    /** 공식 게이트웨이 주소인지 확인하고 정규화한 주소를 돌려준다. */
    public static String requireOfficial(String endpoint) {
        HttpUrl url = HttpUrl.parse(endpoint);
        if (url == null || !url.isHttps() || !ALLOWED_HOSTS.contains(url.host()) || url.port() != 443
                || url.query() != null || url.fragment() != null || !url.username().isEmpty() || !url.password().isEmpty()) {
            throw new IllegalArgumentException("공식 공공데이터 게이트웨이 주소가 아닙니다.");
        }
        return url.toString();
    }

    public BodyCall get(String endpoint, Map<String, String> query) {
        var call = api.get(requireOfficial(endpoint), query);
        return new BodyCall() {
            @Override public String execute() { return fetch(call); }
            @Override public void cancel() { call.cancel(); }
        };
    }

    private static String fetch(Call<ResponseBody> call) {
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
                return body.string();
            }
        } catch (InterruptedIOException e) {
            throw new FetchFailure(SyncIssue.TIMEOUT);
        } catch (IOException e) {
            throw new FetchFailure(SyncIssue.NETWORK);
        }
    }
}
