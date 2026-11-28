package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.StoreDetailRepository;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.review.ReviewStats;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.BusinessStatus;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.SourceLink;
import org.example.rsis.domain.store.StoreDetail;
import org.example.rsis.domain.sync.SourceRecordStatus;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.MenuItemEntity;
import org.example.rsis.infrastructure.persistence.entity.ReviewEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreSourceRecordEntity;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** {@link StoreDetailRepository}의 JPA 구현. Entity는 여기서 도메인 레코드로 바꿔 밖으로 내보내지 않는다. */
public final class JpaStoreDetailRepository implements StoreDetailRepository {

    private final JpaTransactionRunner tx;

    public JpaStoreDetailRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override
    public Optional<StoreDetail> findDetail(long storeId) {
        var em = tx.currentEntityManager();
        StoreEntity s = em.find(StoreEntity.class, storeId);
        if (s == null || s.getDeletedAt() != null) {
            return Optional.empty();
        }
        Set<OverrideField> overridden = EnumSet.noneOf(OverrideField.class);
        em.createQuery("select o.key.fieldName from StoreOverrideEntity o where o.key.storeId = :id", String.class)
                .setParameter("id", storeId)
                .getResultList()
                .forEach(column -> OverrideField.fromColumn(column).ifPresent(overridden::add));
        List<SourceLink> sources = em.createQuery(
                        "select r from StoreSourceRecordEntity r where r.storeId = :id order by r.id", StoreSourceRecordEntity.class)
                .setParameter("id", storeId)
                .getResultList().stream()
                .map(r -> new SourceLink(r.getSourceCode(), SourceLink.sourceOf(r.getSourceCode()), r.getExternalKey(),
                        r.getMatchStatus(), Optional.ofNullable(r.getMatchConfidence()), r.getLastSeenAt(),
                        SourceRecordStatus.MISSING.name().equals(r.getSourceStatus())))
                .toList();
        return Optional.of(new StoreDetail(
                s.getId(),
                s.getName(),
                BusanDistrict.fromCode(s.getDistrictCode()),
                FoodType.fromCode(s.getCategoryCode()),
                text(s.getRoadAddress()),
                text(s.getJibunAddress()),
                text(s.getPhone()),
                text(s.getBusinessHours()),
                text(s.getDescription()),
                text(s.getRepresentativeMenu()),
                GeoPoint.ofNullable(s.getLatitude(), s.getLongitude()),
                text(s.getImageUrl()),
                statusOf(s.getBusinessStatus()),
                JpaStoreQueryRepository.certificationsOf(s),
                overridden,
                sources,
                s.getUpdatedAt()));
    }

    @Override
    public List<MenuItem> menus(long storeId) {
        return tx.currentEntityManager()
                .createQuery("select m from MenuItemEntity m where m.storeId = :id order by m.displayOrder, m.id",
                        MenuItemEntity.class)
                .setParameter("id", storeId)
                .getResultList().stream()
                .map(m -> new MenuItem(m.getId(), m.getName(), m.getPriceKrw(), text(m.getDescription()),
                        text(m.getImageUrl()), m.isSignature()))
                .toList();
    }

    @Override
    public ReviewStats reviewStats(long storeId) {
        long[] counts = new long[5];
        tx.currentEntityManager()
                .createQuery("select r.rating, count(r) from ReviewEntity r"
                        + " where r.storeId = :id and r.deletedAt is null group by r.rating", Object[].class)
                .setParameter("id", storeId)
                .getResultList()
                .forEach(row -> {
                    int rating = ((Number) row[0]).intValue();
                    if (rating >= 1 && rating <= 5) {
                        counts[rating - 1] = ((Number) row[1]).longValue();
                    }
                });
        return ReviewStats.of(counts);
    }

    @Override
    public PageResult<Review> reviews(long storeId, ReviewSort sort, PageRequest page) {
        var em = tx.currentEntityManager();
        long total = em.createQuery("select count(r) from ReviewEntity r where r.storeId = :id and r.deletedAt is null",
                        Long.class)
                .setParameter("id", storeId)
                .getSingleResult();
        if (total == 0) {
            return new PageResult<>(List.of(), page, 0);
        }
        String order = switch (sort) {
            case LATEST -> " order by r.createdAt desc, r.id desc";
            case RATING_DESC -> " order by r.rating desc, r.createdAt desc, r.id desc";
            case RATING_ASC -> " order by r.rating asc, r.createdAt desc, r.id desc";
        };
        // 작성자는 논리 참조라 회원이 없거나 탈퇴했어도 리뷰는 보여 준다(left join, 물리 FK 없음).
        List<Object[]> rows = em.createQuery("select r, u.displayName, u.status from ReviewEntity r"
                        + " left join AppUserEntity u on u.id = r.authorId"
                        + " where r.storeId = :id and r.deletedAt is null" + order, Object[].class)
                .setParameter("id", storeId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
        List<Review> items = rows.stream().map(row -> {
            ReviewEntity r = (ReviewEntity) row[0];
            String name = (String) row[1];
            boolean active = name != null && !"WITHDRAWN".equals(row[2]);
            return new Review(r.getId(), r.getAuthorId(), active ? Optional.of(name) : Optional.empty(),
                    r.getTitle(), r.getBody(), r.getRating(), r.getCreatedAt());
        }).toList();
        return new PageResult<>(items, page, total);
    }

    private static Optional<String> text(String value) {
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }

    private static BusinessStatus statusOf(String code) {
        try {
            return BusinessStatus.valueOf(code);
        } catch (IllegalArgumentException | NullPointerException e) {
            return BusinessStatus.UNKNOWN;
        }
    }
}
