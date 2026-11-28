package org.example.rsis.infrastructure.persistence.repository;

import jakarta.persistence.TypedQuery;
import org.example.rsis.application.port.persistence.StoreQueryRepository;
import org.example.rsis.application.port.persistence.StoreRecommendRepository;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.domain.store.StoreRecommendation;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * 탐색 검색 JPQL. 조건은 바인딩 파라미터로만 넣는다(문자열 이어붙이기 금지).
 * 검색어는 정규화 상호({@code normalized_name})와 도로명·지번 주소(소문자)에 대해 부분 일치로 찾는다.
 */
public final class JpaStoreQueryRepository implements StoreQueryRepository, StoreRecommendRepository {

    private static final char LIKE_ESCAPE = '\\';

    private final JpaTransactionRunner tx;

    public JpaStoreQueryRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override
    public PageResult<StoreSummary> search(StoreSearchCriteria criteria, PageRequest page) {
        StringBuilder where = new StringBuilder(" where s.deletedAt is null");
        Map<String, Object> params = new LinkedHashMap<>();

        if (!criteria.query().isEmpty()) {
            String normalized = StoreText.normalizeName(criteria.query());
            String raw = criteria.query().toLowerCase(Locale.ROOT);
            where.append(" and (")
                    .append(normalized.isEmpty() ? "1 = 0" : "s.normalizedName like :name escape '\\'")
                    .append(" or lower(s.roadAddress) like :address escape '\\'")
                    .append(" or lower(s.jibunAddress) like :address escape '\\')");
            if (!normalized.isEmpty()) {
                params.put("name", contains(normalized));
            }
            params.put("address", contains(raw));
        }
        criteria.district().ifPresent(d -> {
            where.append(" and s.districtCode = :district");
            params.put("district", d.code());
        });
        criteria.category().ifPresent(c -> {
            where.append(" and s.categoryCode = :category");
            params.put("category", c.name());
        });
        appendCertifications(where, criteria.certifications());
        if (criteria.openOnly()) {
            where.append(" and s.businessStatus <> 'CLOSED'");
        }
        String order = switch (criteria.sort()) {
            case NAME_ASC -> " order by s.name asc, s.id asc";
            case UPDATED_DESC -> " order by s.updatedAt desc, s.id asc";
        };

        var em = tx.currentEntityManager();
        TypedQuery<Long> countQuery = em.createQuery("select count(s) from StoreEntity s" + where, Long.class);
        TypedQuery<StoreEntity> pageQuery = em.createQuery("select s from StoreEntity s" + where + order, StoreEntity.class);
        params.forEach((k, v) -> {
            countQuery.setParameter(k, v);
            pageQuery.setParameter(k, v);
        });
        long total = countQuery.getSingleResult();
        var items = total == 0 ? java.util.List.<StoreEntity>of() : pageQuery
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
        return new PageResult<>(items.stream().map(JpaStoreQueryRepository::toSummary).toList(), page, total);
    }

    @Override
    public Optional<StoreRecommendation> pick(RecommendationCriteria criteria, long selection, OptionalLong excludedId) {
        StringBuilder where = new StringBuilder(" where s.deletedAt is null");
        Map<String, Object> params = new LinkedHashMap<>();
        if (!criteria.category().foodTypes().isEmpty()) {
            where.append(" and s.categoryCode in :categories");
            params.put("categories", criteria.category().foodTypes().stream().map(FoodType::name).toList());
        }
        appendCertifications(where, criteria.certifications());
        if (excludedId.isPresent()) {
            where.append(" and s.id <> :excludedId");
            params.put("excludedId", excludedId.getAsLong());
        }
        var em = tx.currentEntityManager();
        var count = em.createQuery("select count(s) from StoreEntity s" + where, Long.class);
        var candidates = em.createQuery("select s from StoreEntity s" + where + " order by s.id", StoreEntity.class);
        params.forEach((key, value) -> {
            count.setParameter(key, value);
            candidates.setParameter(key, value);
        });
        long total = count.getSingleResult();
        if (total == 0) {
            return Optional.empty();
        }
        int offset = Math.toIntExact(Math.floorMod(selection, total));
        candidates.setMaxResults(1);
        // 조회 사이에 동기화가 후보를 지웠다면 남은 첫 후보를 사용한다.
        var selected = candidates.setFirstResult(offset).getResultList();
        if (selected.isEmpty() && offset != 0) {
            selected = candidates.setFirstResult(0).getResultList();
        }
        return selected.stream().findFirst().map(store -> new StoreRecommendation(toSummary(store),
                Optional.ofNullable(store.getRepresentativeMenu()).filter(menu -> !menu.isBlank())));
    }

    private static void appendCertifications(StringBuilder where, Set<Certification> certifications) {
        for (Certification certification : certifications) {
            where.append(switch (certification) {
                case EXEMPLARY -> " and s.exemplary = true";
                case GOOD_PRICE -> " and s.goodPrice = true";
                case KIDS_CARD -> " and s.kidsCard = true";
                case BUSAN_FOOD -> " and s.busanFood = true";
            });
        }
    }

    static StoreSummary toSummary(StoreEntity s) {
        return new StoreSummary(
                s.getId(),
                s.getName(),
                BusanDistrict.fromCode(s.getDistrictCode()),
                FoodType.fromCode(s.getCategoryCode()),
                s.getRoadAddress() != null ? s.getRoadAddress() : s.getJibunAddress(),
                certificationsOf(s),
                GeoPoint.ofNullable(s.getLatitude(), s.getLongitude()),
                Optional.ofNullable(s.getImageUrl()).filter(url -> !url.isBlank()));
    }

    static Set<Certification> certificationsOf(StoreEntity s) {
        Set<Certification> certs = EnumSet.noneOf(Certification.class);
        if (s.isExemplary()) certs.add(Certification.EXEMPLARY);
        if (s.isGoodPrice()) certs.add(Certification.GOOD_PRICE);
        if (s.isKidsCard()) certs.add(Certification.KIDS_CARD);
        if (s.isBusanFood()) certs.add(Certification.BUSAN_FOOD);
        return certs;
    }

    /** LIKE 와일드카드를 이스케이프한 부분 일치 패턴. */
    static String contains(String value) {
        StringBuilder out = new StringBuilder("%");
        for (char ch : value.toCharArray()) {
            if (ch == '%' || ch == '_' || ch == LIKE_ESCAPE) {
                out.append(LIKE_ESCAPE);
            }
            out.append(ch);
        }
        return out.append('%').toString();
    }
}
