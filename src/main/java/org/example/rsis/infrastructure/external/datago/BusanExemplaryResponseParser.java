package org.example.rsis.infrastructure.external.datago;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoRemoteErrorException.Origin;
import org.example.rsis.application.port.external.DatagoResponseParser;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.FoodTypeClassifier;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 부산광역시 구·군 모범음식점(15034029) {@code getTblFnrstrnStusInfo} JSON 파서. 2026-11-28 실측 268건 기준.
 *
 * <pre>
 * response.header.resultCode   "00" 성공 (그 외는 서비스 오류, resultMsg)
 * response.body.totalCount     전체 건수 — 문자열 숫자("268")
 * response.body.pageNo/numOfRows 페이지 — 문자열 숫자
 * response.body.items.item[]   항목. 한 건이면 객체, 빈 페이지면 items가 ""이거나 item이 없을 수 있다
 * </pre>
 *
 * 항목에는 레코드 ID가 없다. 외부 키는 {@code 정규화 상호 | 구·군 코드 | 도로명·건물번호}(도로명이 없으면 정규화 지번)의
 * SHA-256 앞 24자로 만든다. 실측에서 동구 데이터가 {@code gugun} "동구"/"부산광역시 동구"와 주소 표기만 바꿔 최대 3번
 * 반복되는데, 이 키로 같은 가게가 같은 키가 되어 동기화 정책(중복 키 건너뜀)으로 한 번만 반영된다.
 *
 * <p>항목 매핑: {@code bsnsNm} → 상호, {@code addrRoad}/{@code addrJibun} → 도로명/지번 주소, {@code gugun} → 구·군,
 * {@code tel} → 전화, {@code menu} → 대표 메뉴, {@code lat}/{@code lng}(문자열) → 좌표(부산 범위 밖이면 버림),
 * {@code bsnsCond}(없으면 {@code bsnsSector}) → 업종, {@code dataDay} → 출처 기준일. {@code specDate}(지정일)·
 * {@code ovrdDate}는 원본 payload에만 남긴다.
 */
public final class BusanExemplaryResponseParser implements DatagoResponseParser {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final BigDecimal MIN_LAT = new BigDecimal("34.8");
    private static final BigDecimal MAX_LAT = new BigDecimal("35.5");
    private static final BigDecimal MIN_LNG = new BigDecimal("128.7");
    private static final BigDecimal MAX_LNG = new BigDecimal("129.4");

    @Override
    public PublicDataSource source() {
        return PublicDataSource.BUSAN_EXEMPLARY;
    }

    @Override
    public ImportedStorePage parse(String responseBody) {
        JsonNode response = DatagoJson.readOrThrowGatewayError(responseBody).path("response");
        if (response.isMissingNode()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_ROOT", "response 노드가 없습니다");
        }
        JsonNode header = response.path("header");
        String code = DatagoJson.text(header.path("resultCode"), null);
        if (!"00".equals(code)) {
            String message = DatagoJson.text(header.path("resultMsg"), "결과 코드 없음");
            throw new DatagoRemoteErrorException(Origin.SERVICE, code == null ? "MISSING_CODE" : code, message);
        }
        JsonNode body = response.path("body");
        if (!body.isObject()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_BODY", "body 노드가 없습니다");
        }

        List<ImportedStoreRecord> records = new ArrayList<>();
        JsonNode items = body.path("items");
        JsonNode item = items.path("item");
        if (item.isArray()) {
            item.forEach(node -> records.add(toRecord(node)));
        } else if (item.isObject()) {
            records.add(toRecord(item)); // 한 건일 때 배열 대신 객체로 오는 경우 대비
        } else if (!isEmptyPage(items, item)) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "INVALID_ITEMS", "항목 형식이 올바르지 않습니다");
        }

        return new ImportedStorePage(
                requiredInt(body, "pageNo"),
                requiredInt(body, "numOfRows"),
                requiredInt(body, "totalCount"),
                records);
    }

    /** 성공한 빈 페이지: {@code items}가 없거나 ""이거나, {@code items.item}이 없다. */
    private static boolean isEmptyPage(JsonNode items, JsonNode item) {
        boolean noItem = item.isMissingNode() || item.isNull();
        boolean emptyItems = items.isMissingNode() || items.isNull() || items.isObject()
                || (items.isTextual() && items.asText().isBlank());
        return noItem && emptyItems;
    }

    @Override
    public ImportedStoreRecord parseItem(String normalizedPayload) {
        return toRecord(DatagoJson.readItem(normalizedPayload));
    }

    private static int requiredInt(JsonNode body, String field) {
        var value = DatagoJson.decimal(body.path(field));
        try {
            if (value != null) {
                return value.intValueExact();
            }
        } catch (ArithmeticException ignored) {
            // 페이지 메타데이터는 정수여야 한다.
        }
        throw new DatagoRemoteErrorException(Origin.MALFORMED, "INVALID_PAGE_METADATA", "페이지 정보가 올바르지 않습니다");
    }

    private ImportedStoreRecord toRecord(JsonNode item) {
        String name = field(item, "bsnsNm");
        if (name == null) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_NAME", "상호가 없는 항목이 있습니다");
        }
        String road = field(item, "addrRoad");
        String jibun = field(item, "addrJibun");
        if (road == null && jibun == null) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_ADDRESS", "주소가 없는 항목이 있습니다");
        }
        Optional<BusanDistrict> district = BusanDistrict.fromText(field(item, "gugun"))
                .or(() -> BusanDistrict.fromText(road))
                .or(() -> BusanDistrict.fromText(jibun));
        String menu = field(item, "menu");
        String payload = DatagoJson.canonical(item);

        return new ImportedStoreRecord(
                PublicDataSource.BUSAN_EXEMPLARY,
                externalKey(name, district, road, jibun),
                name,
                road,
                jibun,
                district,
                field(item, "tel"),
                null,
                null,
                menu,
                coordinates(item),
                null,
                category(field(item, "bsnsCond"), field(item, "bsnsSector"), name, menu),
                dataDay(field(item, "dataDay")),
                DatagoJson.sha256(payload),
                payload);
    }

    /** 주소 표기(시 이름 생략·괄호 동 이름·공백)가 달라도 같은 가게면 같은 키. */
    static String externalKey(String name, Optional<BusanDistrict> district, String road, String jibun) {
        String place = StoreText.roadKey(road);
        if (place.isEmpty()) {
            place = jibun == null ? "" : jibun.replaceAll("\\s+", "");
        }
        String basis = StoreText.normalizeName(name) + "|" + district.map(BusanDistrict::code).orElse("") + "|" + place;
        return "ex-" + DatagoJson.sha256(basis).substring(0, 24);
    }

    /** 업종 원문을 우선하고, "기타"·"뷔페"·"일반음식점"처럼 업종을 알 수 없으면 상호·메뉴로 추정한다. */
    static FoodType category(String condition, String sector, String name, String menu) {
        String text = condition != null ? condition : sector;
        if (text != null) {
            if (text.contains("중국") || text.contains("중식")) return FoodType.CHINESE;
            if (text.contains("일식")) return FoodType.JAPANESE;
            if (text.contains("양식") || text.contains("외국음식")) return FoodType.WESTERN;
            if (text.contains("패스트푸드")) return FoodType.FASTFOOD;
            if (text.contains("분식")) return FoodType.SNACK;
            if (text.contains("한식") || text.contains("탕류") || text.contains("식육") || text.contains("회집")
                    || text.contains("횟집") || text.contains("생선회") || text.contains("복어")) return FoodType.KOREAN;
        }
        return FoodTypeClassifier.classify(name, menu);
    }

    private static Optional<GeoPoint> coordinates(JsonNode item) {
        BigDecimal lat = DatagoJson.decimal(item.path("lat"));
        BigDecimal lng = DatagoJson.decimal(item.path("lng"));
        if (lat == null || lng == null || lat.compareTo(MIN_LAT) < 0 || lat.compareTo(MAX_LAT) > 0
                || lng.compareTo(MIN_LNG) < 0 || lng.compareTo(MAX_LNG) > 0) {
            return Optional.empty();
        }
        return GeoPoint.ofNullable(lat, lng);
    }

    private static Optional<Instant> dataDay(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(value).atStartOfDay(SEOUL).toInstant());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static String field(JsonNode item, String name) {
        return StoreText.blankToNull(DatagoJson.text(item.path(name), null));
    }
}
