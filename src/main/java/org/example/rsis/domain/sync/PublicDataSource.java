package org.example.rsis.domain.sync;

import org.example.rsis.domain.store.Certification;

/**
 * 공공데이터 출처의 정적 스펙. DB에 저장하지 않고 코드에서만 관리한다.
 * {@code STORE_SOURCE_RECORD.source_code}, {@code SYNC_RUN.source_code}에는 {@link #name()}을 저장한다.
 */
public enum PublicDataSource {

    BUSAN_FOOD(
            "BUSAN_FOOD_KR", "15063472", "부산맛집정보", "부산광역시",
            "https://apis.data.go.kr/6260000/FoodService",
            "getFoodKr",
            "https://www.data.go.kr/data/15063472/openapi.do",
            "admin.data.api.busan-food.token", "RSIS_DATAGO_BUSAN_FOOD_KEY",
            Certification.BUSAN_FOOD, ImportPolicy.CREATE_OR_ENRICH),
    BUSAN_EXEMPLARY(
            "BUSAN_EXEMPLARY_LIST", "15034029", "구·군 모범음식점", "부산광역시",
            "https://apis.data.go.kr/6260000/BusanTblFnrstrnStusService",
            "getTblFnrstrnStusInfo",
            "https://www.data.go.kr/data/15034029/openapi.do",
            "admin.data.api.busan-exemplary.token", "RSIS_DATAGO_BUSAN_EXEMPLARY_KEY",
            Certification.EXEMPLARY, ImportPolicy.CREATE_OR_ENRICH),
    BUSAN_KIDS_CARD(
            "BUSAN_KIDS_CARD_LIST", "15102055", "아동급식카드 가맹점", "부산광역시",
            "https://api.odcloud.kr/api/15102055/v1",
            "uddi:24e48502-f670-43bb-a236-aff75635dc3b",
            "https://www.data.go.kr/data/15102055/fileData.do",
            "admin.data.api.busan-kids-card.token", "RSIS_DATAGO_BUSAN_KIDS_CARD_KEY",
            Certification.KIDS_CARD, ImportPolicy.ENRICH_EXISTING_ONLY);

    private final String operationCode;
    private final String datasetId;
    private final String displayName;
    private final String providerName;
    private final String apiBaseUrl;
    private final String operationPath;
    private final String catalogUrl;
    private final String tokenPropKey;
    private final String envVarName;
    private final Certification certification;
    private final ImportPolicy importPolicy;

    PublicDataSource(String operationCode, String datasetId, String displayName, String providerName,
                     String apiBaseUrl, String operationPath, String catalogUrl, String tokenPropKey, String envVarName,
                     Certification certification, ImportPolicy importPolicy) {
        this.operationCode = operationCode;
        this.datasetId = datasetId;
        this.displayName = displayName;
        this.providerName = providerName;
        this.apiBaseUrl = apiBaseUrl;
        this.operationPath = operationPath;
        this.catalogUrl = catalogUrl;
        this.tokenPropKey = tokenPropKey;
        this.envVarName = envVarName;
        this.certification = certification;
        this.importPolicy = importPolicy;
    }

    public String sourceCode() { return name(); }
    public String operationCode() { return operationCode; }
    public String datasetId() { return datasetId; }
    public String displayName() { return displayName; }
    public String providerName() { return providerName; }
    public String apiBaseUrl() { return apiBaseUrl; }
    public String operationPath() { return operationPath; }
    public String catalogUrl() { return catalogUrl; }
    public String tokenPropKey() { return tokenPropKey; }
    /** 이 출처 전용 인증키 환경변수. 없으면 공통 키({@code ODCLOUD_API_KEY})로 넘어간다. */
    public String envVarName() { return envVarName; }
    /** 이 출처에 LINKED로 연결된 음식점에 켜지는 인증 배지. */
    public Certification certification() { return certification; }
    public ImportPolicy importPolicy() { return importPolicy; }
}
