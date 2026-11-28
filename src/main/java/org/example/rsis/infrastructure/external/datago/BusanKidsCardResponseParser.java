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
import org.example.rsis.domain.sync.SyncIssue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 부산광역시 아동급식카드 가맹점(15102055) 파일데이터 변환 API({@code api.odcloud.kr}) JSON 파서. 2026-11-28 실측 34,685건 기준.
 *
 * <pre>
 * page / perPage / totalCount / currentCount / matchCount   숫자
 * data[]   항목(한글 키): 가맹점명칭 · 도로명주소 · 지번주소 · 전화번호 · 업종 · 위도 · 경도 · 가맹점기준일자
 * 오류     HTTP 4xx/5xx 또는 {"code": -4, "msg": "..."} 형태
 * </pre>
 *
 * <ul>
 *   <li>음식점이 아닌 가맹점(편의점·마트·정육점·식품잡화 등 업종, 업종이 음식이어도 편의점 상호)은 반영하지 않고 {@code skipped}로 센다.</li>
 *   <li>레코드 ID가 없어 외부 키는 {@code 정규화 상호 | 구·군 코드 | 도로명·건물번호}(없으면 지번)의 해시로 만든다.</li>
 *   <li>보강 전용 출처({@code ENRICH_EXISTING_ONLY})라 기존 음식점과 맞는 곳에만 배지가 켜진다.</li>
 * </ul>
 */
public final class BusanKidsCardResponseParser implements DatagoResponseParser {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 실측 업종 중 음식점이 아닌 값. */
    static final Set<String> NON_FOOD = Set.of("편의점", "식품잡화", "할인점/슈퍼마켓", "식품류제조업", "농협(마트)",
            "농협(기타)", "정육점", "연쇄점", "용역서비스(연구 번역등)", "자동판매기", "기타4");
    /** 업종이 "일반대중음식"으로 들어온 편의점 상호. */
    private static final Pattern CONVENIENCE = Pattern.compile(
            "^(\\(gs\\)\\s*25|gs\\s*25|지에스25|씨유\\s|cu\\s)|세븐일레븐|7-eleven|이마트24|이마트 24|미니스톱",
            Pattern.CASE_INSENSITIVE);

    @Override
    public PublicDataSource source() {
        return PublicDataSource.BUSAN_KIDS_CARD;
    }

    @Override
    public ImportedStorePage parse(String responseBody) {
        JsonNode root = DatagoJson.readOrThrowGatewayError(responseBody);
        if (root.has("code") && !root.has("data")) {
            throw new DatagoRemoteErrorException(Origin.SERVICE, DatagoJson.text(root.path("code"), "UNKNOWN"),
                    DatagoJson.text(root.path("msg"), "서비스 오류"));
        }
        JsonNode data = root.path("data");
        if (!data.isArray()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_DATA", "data 배열이 없습니다");
        }
        List<ImportedStoreRecord> records = new ArrayList<>();
        int skipped = 0;
        for (JsonNode item : data) {
            if (isRestaurant(item)) {
                records.add(toRecord(item));
            } else {
                skipped++;
            }
        }
        return new ImportedStorePage(requiredInt(root, "page"), requiredInt(root, "perPage"),
                requiredInt(root, "totalCount"), records, skipped);
    }

    @Override
    public ImportedStoreRecord parseItem(String normalizedPayload) {
        return toRecord(DatagoJson.readItem(normalizedPayload));
    }

    /** odcloud 오류 코드: -4 등록되지 않은 키, -401 인증 실패. 그 밖은 서비스 오류. */
    @Override
    public SyncIssue classify(DatagoRemoteErrorException error) {
        if (error.origin() == Origin.SERVICE) {
            return switch (error.code()) {
                case "-4" -> SyncIssue.UNREGISTERED_KEY;
                case "-401" -> SyncIssue.ACCESS_DENIED;
                default -> SyncIssue.REMOTE_ERROR;
            };
        }
        return DatagoResponseParser.super.classify(error);
    }

    static boolean isRestaurant(JsonNode item) {
        String type = DatagoJson.text(item.path("업종"), "");
        String name = DatagoJson.text(item.path("가맹점명칭"), "");
        return !NON_FOOD.contains(type) && !name.isBlank() && !CONVENIENCE.matcher(name.strip()).find();
    }

    private static int requiredInt(JsonNode root, String field) {
        var value = DatagoJson.decimal(root.path(field));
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
        String name = field(item, "가맹점명칭");
        if (name == null) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_NAME", "상호가 없는 항목이 있습니다");
        }
        String road = StoreText.cleanAddress(field(item, "도로명주소"));
        String jibun = StoreText.cleanAddress(field(item, "지번주소"));
        Optional<BusanDistrict> district = BusanDistrict.fromText(road).or(() -> BusanDistrict.fromText(jibun));
        String payload = DatagoJson.canonical(item);
        return new ImportedStoreRecord(
                PublicDataSource.BUSAN_KIDS_CARD,
                externalKey(name, district, road, jibun),
                name,
                road,
                jibun,
                district,
                StoreText.formatPhone(field(item, "전화번호")),
                null,
                null,
                null,
                GeoPoint.inBusan(DatagoJson.decimal(item.path("위도")), DatagoJson.decimal(item.path("경도"))),
                null,
                category(field(item, "업종"), name),
                day(field(item, "가맹점기준일자")),
                DatagoJson.sha256(payload),
                payload);
    }

    static String externalKey(String name, Optional<BusanDistrict> district, String road, String jibun) {
        String place = StoreText.roadKey(road);
        if (place.isEmpty()) {
            place = jibun == null ? "" : jibun.replaceAll("\\s+", "");
        }
        String basis = StoreText.normalizeName(name) + "|" + district.map(BusanDistrict::code).orElse("") + "|" + place;
        return "kc-" + DatagoJson.sha256(basis).substring(0, 24);
    }

    static FoodType category(String type, String name) {
        if (type != null) {
            switch (type) {
                case "한식": return FoodType.KOREAN;
                case "중식": return FoodType.CHINESE;
                case "일식": return FoodType.JAPANESE;
                case "양식": return FoodType.WESTERN;
                case "패스트푸드": return FoodType.FASTFOOD;
                case "제과점": return FoodType.DESSERT;
                case "커피전문점": return FoodType.DRINK;
                default: break;
            }
        }
        return FoodTypeClassifier.classify(name, null);
    }

    private static Optional<Instant> day(String value) {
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
