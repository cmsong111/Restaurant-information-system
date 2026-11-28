package org.example.rsis.domain.store;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** 검색·출처 병합용 문자열 정규화. */
public final class StoreText {

    private StoreText() {
    }

    /**
     * 상호 비교용: 유니코드 NFKC 정규화 → 소문자 → 한글·영문·숫자 외 문자(공백·구두점·괄호) 제거.
     * "마파람 해물찜 해물탕 구서본점"과 "마파람해물찜해물탕 구서본점"이 같은 값이 된다.
     */
    public static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        String nfkc = Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(nfkc.length());
        nfkc.codePoints()
                .filter(cp -> Character.isLetterOrDigit(cp))
                .forEach(out::appendCodePoint);
        return out.toString();
    }

    /**
     * 숫자만 남긴 국내 전화번호. 국제 형식(+82, 82로 시작하는 10자리 이상)은 앞자리 0으로 바꾼다.
     * "82517423600" → "0517423600". 비어 있으면 빈 문자열.
     */
    public static String normalizePhone(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        return digits.startsWith("82") && digits.length() >= 10 ? "0" + digits.substring(2) : digits;
    }

    /**
     * 화면·저장용 전화번호 형식. "82517423600" → "051-742-3600", "050713499891" → "0507-1349-9891",
     * "01058545664" → "010-5854-5664", "15881234" → "1588-1234". 형식을 알 수 없으면 원문을 다듬어 돌려주고, 비어 있으면 null.
     */
    public static String formatPhone(String phone) {
        String raw = blankToNull(phone);
        if (raw == null) {
            return null;
        }
        String d = normalizePhone(raw);
        if (d.startsWith("02") && (d.length() == 9 || d.length() == 10)) {
            return d.substring(0, 2) + "-" + d.substring(2, d.length() - 4) + "-" + d.substring(d.length() - 4);
        }
        if (d.startsWith("050") && d.length() == 12) {
            return d.substring(0, 4) + "-" + d.substring(4, 8) + "-" + d.substring(8);
        }
        if (d.startsWith("0") && (d.length() == 10 || d.length() == 11)) {
            return d.substring(0, 3) + "-" + d.substring(3, d.length() - 4) + "-" + d.substring(d.length() - 4);
        }
        if ((d.startsWith("15") || d.startsWith("16") || d.startsWith("18")) && d.length() == 8) {
            return d.substring(0, 4) + "-" + d.substring(4);
        }
        return raw;
    }

    private static final Pattern FOREIGN_SUFFIX = Pattern.compile(",\\s*Busan,\\s*\\d{5},\\s*(대한민국|한국)\\s*$");

    /**
     * 주소 표기 다듬기: 줄바꿈·연속 공백을 한 칸으로, 영문 지도 서비스식 꼬리(", Busan, 48099, 대한민국")를 지운다. 비어 있으면 null.
     */
    public static String cleanAddress(String address) {
        String value = blankToNull(address);
        if (value == null) {
            return null;
        }
        return blankToNull(FOREIGN_SUFFIX.matcher(value.replaceAll("\\s+", " ")).replaceAll(""));
    }

    private static final Pattern ROAD = Pattern.compile("([가-힣A-Za-z0-9]+(?:로|길))\\s*(\\d+(?:-\\d+)?)");
    private static final Pattern LOOSE_ROAD = Pattern.compile("([가-힣A-Za-z]+[0-9]*(?:대로|로|길))\\s*(\\d+)");
    private static final Pattern BRANCH_ROAD = Pattern.compile("(\\d+)번[가-힣]?길");

    /**
     * 주소가 잘려 들어온 경우까지 맞춰 보는 느슨한 도로 키: 도로명 + 첫 번호.
     * "구덕로22번길 3" → "구덕로 22", "구덕로 22" → "구덕로 22". 같은 길의 이웃 건물도 같아질 수 있어 상호와 함께만 쓴다.
     */
    public static String looseRoadKey(String roadAddress) {
        if (roadAddress == null) {
            return "";
        }
        var m = LOOSE_ROAD.matcher(BRANCH_ROAD.matcher(roadAddress).replaceAll(" $1 "));
        return m.find() ? m.group(1) + " " + m.group(2) : "";
    }

    /**
     * 도로명·건물번호 비교 키. "중앙대로180번길 12-10 (초량동)", "부산 동구 중앙대로180번길12-10" → "중앙대로180번길 12-10".
     * 도로명 패턴이 없으면 빈 문자열.
     */
    public static String roadKey(String roadAddress) {
        if (roadAddress == null) {
            return "";
        }
        var m = ROAD.matcher(roadAddress);
        return m.find() ? m.group(1) + " " + m.group(2) : "";
    }

    /** 컬럼 길이를 넘으면 잘라 끝에 "…"를 붙인다. null은 그대로. */
    public static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength - 1) + "…";
    }

    /** 앞뒤 공백을 지우고 비어 있으면 null. */
    public static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
