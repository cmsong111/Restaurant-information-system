package org.example.rsis.infrastructure.external.datago;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoRemoteErrorException.Origin;
import org.example.rsis.application.port.external.DatagoResponseParser;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodTypeClassifier;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 부산맛집정보(15063472) {@code getFoodKr} JSON 파서.
 *
 * <pre>
 * getFoodKr.header.code      "00" 성공 (그 외 코드는 서비스 오류)
 * getFoodKr.totalCount       전체 건수(숫자)
 * getFoodKr.pageNo/numOfRows 페이지(숫자)
 * getFoodKr.item[]           항목. 빈 페이지면 []
 * </pre>
 *
 * 항목 매핑: {@code UC_SEQ} → 외부 키, {@code PLACE}(없으면 {@code MAIN_TITLE}) → 상호,
 * {@code ADDR1}(+{@code ADDR2}) → 주소, {@code GUGUN_NM} → 구·군, {@code LAT}/{@code LNG} → 좌표,
 * {@code MAIN_IMG_THUMB} → 썸네일, {@code RPRSNTV_MENU} → 대표 메뉴, {@code ITEMCNTNTS} → 소개,
 * {@code USAGE_DAY_WEEK_AND_TIME} → 영업시간, {@code CNTCT_TEL} → 전화. 출처 기준일 필드는 없다.
 */
public final class BusanFoodResponseParser implements DatagoResponseParser {

    private static final String ROOT = "getFoodKr";

    @Override
    public PublicDataSource source() {
        return PublicDataSource.BUSAN_FOOD;
    }

    @Override
    public ImportedStorePage parse(String responseBody) {
        JsonNode root = DatagoJson.readOrThrowGatewayError(responseBody).path(ROOT);
        if (root.isMissingNode()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_ROOT", ROOT + " 노드가 없습니다");
        }
        String code = DatagoJson.text(root.path("header").path("code"), null);
        if (!"00".equals(code)) {
            String message = DatagoJson.text(root.path("header").path("message"), "결과 코드 없음");
            throw new DatagoRemoteErrorException(Origin.SERVICE, code == null ? "MISSING_CODE" : code, message);
        }

        List<ImportedStoreRecord> records = new ArrayList<>();
        JsonNode items = root.path("item");
        if (items.isArray()) {
            items.forEach(item -> records.add(toRecord(item)));
        } else if (items.isObject()) {
            records.add(toRecord(items)); // 한 건일 때 배열 대신 객체로 오는 경우 대비
        } else if (!items.isMissingNode() && !items.isNull()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "INVALID_ITEMS", "항목 형식이 올바르지 않습니다");
        }

        return new ImportedStorePage(
                requiredInt(root, "pageNo"),
                requiredInt(root, "numOfRows"),
                requiredInt(root, "totalCount"),
                records);
    }

    @Override
    public ImportedStoreRecord parseItem(String normalizedPayload) {
        return toRecord(DatagoJson.readItem(normalizedPayload));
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
        String externalKey = DatagoJson.text(item.path("UC_SEQ"), null);
        if (externalKey == null || externalKey.isBlank()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_UC_SEQ", "UC_SEQ가 없는 항목이 있습니다");
        }
        String name = firstNonBlank(field(item, "PLACE"), field(item, "MAIN_TITLE"), field(item, "TITLE"));
        if (name == null) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "MISSING_NAME", "상호가 없는 항목: UC_SEQ " + externalKey);
        }
        String address = StoreText.cleanAddress(join(field(item, "ADDR1"), field(item, "ADDR2")));
        Optional<BusanDistrict> district = BusanDistrict.fromText(field(item, "GUGUN_NM"))
                .or(() -> BusanDistrict.fromText(address));
        String menu = field(item, "RPRSNTV_MENU");
        String payload = DatagoJson.canonical(item);

        return new ImportedStoreRecord(
                PublicDataSource.BUSAN_FOOD,
                externalKey,
                name,
                address,
                null,
                district,
                StoreText.formatPhone(field(item, "CNTCT_TEL")),
                field(item, "USAGE_DAY_WEEK_AND_TIME"),
                field(item, "ITEMCNTNTS"),
                menu,
                GeoPoint.inBusan(DatagoJson.decimal(item.path("LAT")), DatagoJson.decimal(item.path("LNG"))),
                field(item, "MAIN_IMG_THUMB"),
                FoodTypeClassifier.classify(name, menu),
                Optional.empty(),
                DatagoJson.sha256(payload),
                payload);
    }

    private static String field(JsonNode item, String name) {
        return StoreText.blankToNull(DatagoJson.text(item.path(name), null));
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static String join(String first, String second) {
        if (first == null) {
            return second;
        }
        return second == null ? first : first + " " + second;
    }
}
