package org.example.rsis.domain.sync;

import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.StoreText;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 처음 보는 출처 레코드가 이미 있는 음식점과 같은 곳인지 판정한다. DB·HTTP 없이 메모리 색인으로 동작한다.
 *
 * <p>판정 기준(보수적으로 — 애매하면 검토 대기):
 * <ul>
 *   <li>{@link Kind#LINK} 자동 연결: 상호 일치 + (전화 또는 도로명·건물번호 일치) 95점, 상호 일치 + 좌표 50m 이내 90점,
 *       상호 포함 관계 + 전화 일치 90점</li>
 *   <li>{@link Kind#REVIEW} 검토 대기: 상호 포함 관계 + (도로명 또는 좌표) 80점, 전화·도로명만 일치(상호 변경) 75점,
 *       상호만 일치하고 같은 구·군(또는 구·군 미상) 70점. 자동 연결 후보가 둘 이상이어도 검토 대기</li>
 *   <li>{@link Kind#NONE}: 그 밖</li>
 * </ul>
 *
 * <p>같은 출처가 이미 연결된 음식점은 후보에서 뺀다. 한 출처 안의 서로 다른 키는 서로 다른 항목이므로,
 * 같은 출처 레코드끼리 한 음식점으로 합치지 않는다(음식점 1개 : 출처별 LINKED 1건).
 * 삭제(숨김)한 음식점도 후보에 넣어, 숨긴 음식점이 다른 출처로 다시 생겨나지 않게 한다.
 */
public final class StoreMatcher {

    public enum Kind { LINK, REVIEW, NONE }

    /**
     * @param storeId 가장 유력한 후보. {@link Kind#NONE}이면 빈 값
     * @param basis   판정 근거(예: "상호·전화 일치", "자동 연결 후보 2곳"). 검토 화면에 보여 준다
     */
    public record Result(Kind kind, Optional<Long> storeId, Optional<BigDecimal> confidence, String basis) {
        public static final Result NONE = new Result(Kind.NONE, Optional.empty(), Optional.empty(), "");
    }

    /** 매칭 후보 음식점 하나의 비교용 값. */
    public record Candidate(long storeId, String name, String phone, String roadAddress,
                            Optional<BusanDistrict> district, Optional<GeoPoint> coordinates,
                            Set<PublicDataSource> linkedSources) {
    }

    static final double NEAR_METERS = 50;

    private final Map<Long, Entry> entries = new LinkedHashMap<>();
    private final Map<String, List<Entry>> byName = new HashMap<>();
    private final Map<String, List<Entry>> byPhone = new HashMap<>();
    private final Map<String, List<Entry>> byRoad = new HashMap<>();
    private final Map<String, List<Entry>> byLooseRoad = new HashMap<>();

    public StoreMatcher(Collection<Candidate> candidates) {
        candidates.forEach(this::add);
    }

    /** 이번 반영에서 새로 만든 음식점을 색인에 넣는다. */
    public void add(Candidate candidate) {
        var entry = new Entry(candidate.storeId(), StoreText.normalizeName(candidate.name()), phoneKey(candidate.phone()),
                roadKey(candidate.roadAddress()), StoreText.looseRoadKey(candidate.roadAddress()), candidate.district(), candidate.coordinates(),
                candidate.linkedSources().isEmpty() ? EnumSet.noneOf(PublicDataSource.class) : EnumSet.copyOf(candidate.linkedSources()));
        entries.put(entry.storeId, entry);
        index(byName, entry.name, entry);
        index(byPhone, entry.phone, entry);
        index(byRoad, entry.road, entry);
        index(byLooseRoad, entry.looseRoad, entry);
    }

    /** 출처를 음식점에 연결했음을 기록한다. 같은 출처의 다음 레코드는 이 음식점과 합치지 않는다. */
    public void link(long storeId, PublicDataSource source) {
        Entry entry = entries.get(storeId);
        if (entry != null) {
            entry.linked.add(source);
        }
    }

    public Result match(ImportedStoreRecord record) {
        String name = StoreText.normalizeName(record.name());
        String phone = phoneKey(record.phone());
        String road = roadKey(record.roadAddress());
        String looseRoad = StoreText.looseRoadKey(record.roadAddress());
        Set<Entry> pool = new java.util.LinkedHashSet<>();
        pool.addAll(byName.getOrDefault(name, List.of()));
        pool.addAll(byPhone.getOrDefault(phone, List.of()));
        pool.addAll(byRoad.getOrDefault(road, List.of()));
        pool.addAll(byLooseRoad.getOrDefault(looseRoad, List.of()));

        List<Scored> scored = new ArrayList<>();
        for (Entry e : pool) {
            if (e.linked.contains(record.source())) {
                continue;
            }
            Scored s = score(e, name, phone, road, looseRoad, record);
            if (s != null) {
                scored.add(s);
            }
        }
        if (scored.isEmpty()) {
            return Result.NONE;
        }
        scored.sort((a, b) -> a.kind != b.kind ? a.kind.compareTo(b.kind) : Integer.compare(b.points, a.points));
        Scored best = scored.get(0);
        boolean ambiguous = best.kind == Kind.LINK && scored.size() > 1 && scored.get(1).kind == Kind.LINK;
        String basis = ambiguous ? best.basis + " · 자동 연결 후보 " + scored.stream().filter(s -> s.kind == Kind.LINK).count() + "곳"
                : best.basis;
        return new Result(ambiguous ? Kind.REVIEW : best.kind, Optional.of(best.storeId),
                Optional.of(BigDecimal.valueOf(best.points).setScale(2)), basis);
    }

    private static Scored score(Entry e, String name, String phone, String road, String looseRoad, ImportedStoreRecord r) {
        boolean nameEq = !name.isEmpty() && name.equals(e.name);
        boolean nameSimilar = nameEq || (name.length() >= 2 && e.name.length() >= 2
                && (name.contains(e.name) || e.name.contains(name)));
        boolean phoneEq = !phone.isEmpty() && phone.equals(e.phone);
        boolean roadEq = !road.isEmpty() && road.equals(e.road);
        boolean looseRoadEq = !looseRoad.isEmpty() && looseRoad.equals(e.looseRoad);
        boolean near = r.coordinates().isPresent() && e.coordinates.isPresent()
                && distanceMeters(r.coordinates().get(), e.coordinates.get()) <= NEAR_METERS;
        boolean sameDistrict = r.district().isEmpty() || e.district.isEmpty() || r.district().equals(e.district);

        if (nameEq && (phoneEq || roadEq)) return new Scored(e.storeId, Kind.LINK, 95, phoneEq ? "상호·전화 일치" : "상호·도로명 주소 일치");
        if (nameEq && near) return new Scored(e.storeId, Kind.LINK, 90, "상호 일치 · 50m 이내");
        if (nameEq && looseRoadEq) return new Scored(e.storeId, Kind.LINK, 90, "상호 일치 · 같은 길 같은 번지대");
        if (nameSimilar && phoneEq) return new Scored(e.storeId, Kind.LINK, 90, "상호 포함 · 전화 일치");
        if (nameSimilar && (roadEq || near)) return new Scored(e.storeId, Kind.REVIEW, 80, roadEq ? "상호 포함 · 도로명 주소 일치" : "상호 포함 · 50m 이내");
        if (nameSimilar && looseRoadEq) return new Scored(e.storeId, Kind.REVIEW, 75, "상호 포함 · 같은 길 같은 번지대");
        if (phoneEq && roadEq) return new Scored(e.storeId, Kind.REVIEW, 75, "전화·도로명 주소 일치 · 상호 다름");
        if (nameEq && sameDistrict) return new Scored(e.storeId, Kind.REVIEW, 70, "상호만 일치");
        return null;
    }

    /** 숫자만 남긴 전화번호. 지역번호 없는 7~8자리는 부산(051)으로 본다. 너무 짧으면 빈 값. */
    static String phoneKey(String phone) {
        String digits = StoreText.normalizePhone(phone);
        if (digits.length() < 7) {
            return "";
        }
        return !digits.startsWith("0") && digits.length() <= 8 ? "051" + digits : digits;
    }

    /** 도로명·건물번호 키({@link StoreText#roadKey}). */
    static String roadKey(String roadAddress) {
        return StoreText.roadKey(roadAddress);
    }

    /** 두 좌표 사이 거리(m, 하버사인). */
    static double distanceMeters(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.latitude().doubleValue());
        double lat2 = Math.toRadians(b.latitude().doubleValue());
        double dLat = lat2 - lat1;
        double dLng = Math.toRadians(b.longitude().doubleValue() - a.longitude().doubleValue());
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * 6_371_000 * Math.asin(Math.sqrt(h));
    }

    private static void index(Map<String, List<Entry>> map, String key, Entry entry) {
        if (!key.isEmpty()) {
            map.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
        }
    }

    private record Scored(long storeId, Kind kind, int points, String basis) { }

    private static final class Entry {
        final long storeId;
        final String name;
        final String phone;
        final String road;
        final String looseRoad;
        final Optional<BusanDistrict> district;
        final Optional<GeoPoint> coordinates;
        final Set<PublicDataSource> linked;

        Entry(long storeId, String name, String phone, String road, String looseRoad, Optional<BusanDistrict> district,
              Optional<GeoPoint> coordinates, Set<PublicDataSource> linked) {
            this.storeId = storeId;
            this.name = name;
            this.phone = phone;
            this.road = road;
            this.looseRoad = looseRoad;
            this.district = district;
            this.coordinates = coordinates;
            this.linked = linked;
        }
    }
}
