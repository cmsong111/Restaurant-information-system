package org.example.rsis.infrastructure.external.datago;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.example.rsis.application.port.external.DatagoRemoteErrorException;
import org.example.rsis.application.port.external.DatagoRemoteErrorException.Origin;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 공공데이터 응답 공통 처리: 게이트웨이 오류(JSON·XML) 감지, 숫자·문자열 혼용 필드 읽기, 항목 정규화 JSON과 해시.
 */
final class DatagoJson {

    static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    private static final Pattern XML_CODE = Pattern.compile("<returnReasonCode>\\s*([^<]*?)\\s*</returnReasonCode>");
    private static final Pattern XML_AUTH = Pattern.compile("<returnAuthMsg>\\s*([^<]*?)\\s*</returnAuthMsg>");

    private DatagoJson() {
    }

    /** 본문을 JSON으로 읽는다. 게이트웨이 오류면 {@link Origin#GATEWAY}, 해석 불가면 {@link Origin#MALFORMED}. */
    static JsonNode readOrThrowGatewayError(String body) {
        if (body == null || body.isBlank()) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "EMPTY_BODY", "응답 본문이 비어 있습니다");
        }
        String trimmed = body.strip();
        if (trimmed.startsWith("<")) {
            throw xmlError(trimmed);
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(trimmed);
        } catch (JsonProcessingException e) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "INVALID_JSON", "JSON으로 읽을 수 없습니다", e);
        }
        JsonNode gateway = root.path("OpenAPI_ServiceResponse").path("cmmMsgHeader");
        if (!gateway.isMissingNode()) {
            throw new DatagoRemoteErrorException(Origin.GATEWAY,
                    text(gateway.path("returnReasonCode"), "UNKNOWN"),
                    text(gateway.path("returnAuthMsg"), text(gateway.path("errMsg"), "게이트웨이 오류")));
        }
        return root;
    }

    /** 저장해 둔 항목 하나의 정규화 JSON을 읽는다. 객체가 아니면 {@link Origin#MALFORMED}. */
    static JsonNode readItem(String payload) {
        try {
            JsonNode item = payload == null ? null : MAPPER.readTree(payload);
            if (item == null || !item.isObject()) {
                throw new DatagoRemoteErrorException(Origin.MALFORMED, "INVALID_PAYLOAD", "저장된 원본이 항목 형식이 아닙니다");
            }
            return item;
        } catch (JsonProcessingException e) {
            throw new DatagoRemoteErrorException(Origin.MALFORMED, "INVALID_PAYLOAD", "저장된 원본을 읽을 수 없습니다", e);
        }
    }

    private static DatagoRemoteErrorException xmlError(String xml) {
        if (!xml.contains("OpenAPI_ServiceResponse")) {
            return new DatagoRemoteErrorException(Origin.MALFORMED, "UNEXPECTED_XML", "JSON 대신 XML 응답을 받았습니다");
        }
        return new DatagoRemoteErrorException(Origin.GATEWAY, first(XML_CODE, xml, "UNKNOWN"), first(XML_AUTH, xml, "게이트웨이 오류"));
    }

    private static String first(Pattern pattern, String text, String fallback) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : fallback;
    }

    /** 문자열·숫자 어느 쪽이든 문자열로. 없거나 null이면 fallback. */
    static String text(JsonNode node, String fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        return node.isValueNode() ? node.asText() : fallback;
    }

    /** 숫자 또는 숫자 문자열("35.1")을 BigDecimal로. 비었거나 숫자가 아니면 null. */
    static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String s = node.asText().strip();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 키를 정렬한 정규화 JSON. 같은 항목이면 키 순서와 무관하게 같은 문자열이 된다. */
    static String canonical(JsonNode item) {
        try {
            Map<String, Object> sorted = MAPPER.convertValue(item, TreeMap.class);
            return MAPPER.writeValueAsString(sorted);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("항목을 직렬화할 수 없습니다", e);
        }
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
