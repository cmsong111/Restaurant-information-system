package org.example.rsis.domain.store;

import java.text.Normalizer;
import java.util.Locale;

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

    /** 숫자만 남긴 전화번호. 비어 있으면 빈 문자열. */
    public static String normalizePhone(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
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
