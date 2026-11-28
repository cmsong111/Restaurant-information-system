package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.domain.sync.SourceRecordStatus;

import jakarta.persistence.EntityManager;
import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.SourceLink;
import org.example.rsis.domain.store.StoreImages;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.MatchStatus;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.StoreField;
import org.example.rsis.domain.sync.StoreMatcher;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreSourceRecordEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** {@link StoreCatalogRepository}의 JPA 구현. 컬럼 길이를 넘는 출처 값은 잘라 저장한다. */
public final class JpaStoreCatalogRepository implements StoreCatalogRepository {

    private final JpaTransactionRunner tx;

    public JpaStoreCatalogRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override
    public Optional<SourceRecordState> findSourceRecord(PublicDataSource source, String externalKey) {
        return em().createQuery("""
                        select r from StoreSourceRecordEntity r
                        where r.sourceCode = :source and r.externalKey = :key""", StoreSourceRecordEntity.class)
                .setParameter("source", source.sourceCode())
                .setParameter("key", externalKey)
                .getResultStream()
                .findFirst()
                .map(r -> new SourceRecordState(r.getId(), r.getStoreId(), MatchStatus.valueOf(r.getMatchStatus()),
                        r.getContentHash()));
    }

    @Override
    public List<StoreMatcher.Candidate> loadMatchCandidates() {
        Map<Long, Set<PublicDataSource>> linked = new HashMap<>();
        em().createQuery("""
                        select r.storeId, r.sourceCode from StoreSourceRecordEntity r
                        where r.storeId is not null and r.matchStatus = 'LINKED'""", Object[].class)
                .getResultList()
                .forEach(row -> SourceLink.sourceOf((String) row[1]).ifPresent(source ->
                        linked.computeIfAbsent((Long) row[0], id -> EnumSet.noneOf(PublicDataSource.class)).add(source)));
        List<StoreMatcher.Candidate> candidates = new ArrayList<>();
        em().createQuery("""
                        select s.id, s.name, s.phone, s.roadAddress, s.districtCode, s.latitude, s.longitude
                        from StoreEntity s where s.originType <> 'MANUAL' order by s.id""", Object[].class)
                .getResultList()
                .forEach(row -> {
                    long id = (Long) row[0];
                    candidates.add(new StoreMatcher.Candidate(id, (String) row[1], (String) row[2], (String) row[3],
                            BusanDistrict.fromCode((String) row[4]),
                            GeoPoint.ofNullable((BigDecimal) row[5], (BigDecimal) row[6]),
                            linked.getOrDefault(id, Set.of())));
                });
        return candidates;
    }

    @Override
    public long createStore(ImportedStoreRecord record, Instant now) {
        StoreEntity store = new StoreEntity(name(record), normalizedName(record), now);
        Set<StoreField> present = EnumSet.noneOf(StoreField.class);
        for (StoreField field : StoreField.values()) {
            if (field.presentIn(record)) {
                present.add(field);
            }
        }
        write(store, record, present);
        em().persist(store);
        em().flush();
        if (store.getImageUrl() == null) {
            // 가게 이미지를 주는 API가 없어 고정 seed 무작위 이미지를 넣는다. 관리자가 바꿀 수 있다.
            store.setImageUrl(StoreImages.placeholderFor(store.getId()));
        }
        return store.getId();
    }

    @Override
    public Optional<StoreState> findStoreState(long storeId) {
        StoreEntity s = em().find(StoreEntity.class, storeId);
        if (s == null) {
            return Optional.empty();
        }
        Set<StoreField> blank = EnumSet.noneOf(StoreField.class);
        if (isBlank(s.getName())) blank.add(StoreField.NAME);
        if ("ETC".equals(s.getCategoryCode())) blank.add(StoreField.CATEGORY);
        if (isBlank(s.getRoadAddress()) && isBlank(s.getJibunAddress())) blank.add(StoreField.ADDRESS);
        if (s.getLatitude() == null) blank.add(StoreField.COORDINATES);
        if (isBlank(s.getPhone())) blank.add(StoreField.PHONE);
        if (isBlank(s.getBusinessHours())) blank.add(StoreField.BUSINESS_HOURS);
        if (isBlank(s.getDescription())) blank.add(StoreField.DESCRIPTION);
        if (isBlank(s.getRepresentativeMenu())) blank.add(StoreField.REPRESENTATIVE_MENU);
        if (isBlank(s.getImageUrl()) || StoreImages.isPlaceholder(s.getImageUrl())) blank.add(StoreField.IMAGE_URL);
        return Optional.of(new StoreState(s.getDeletedAt() != null, blank, overriddenFields(storeId), linkedSources(storeId),
                "MANUAL".equals(s.getOriginType())));
    }

    @Override
    public void writeStoreFields(long storeId, ImportedStoreRecord record, Set<StoreField> fields, Instant now) {
        StoreEntity store = em().find(StoreEntity.class, storeId);
        if (store == null || store.getDeletedAt() != null || fields.isEmpty()) {
            // 없는 음식점(논리 참조)이나 삭제한 음식점은 갱신하지 않는다. 출처 레코드만 갱신된다.
            return;
        }
        write(store, record, fields);
        store.setUpdatedAt(now);
    }

    @Override
    public void refreshCertifications(long storeId) {
        StoreEntity store = em().find(StoreEntity.class, storeId);
        if (store == null) {
            return;
        }
        Set<Certification> certs = EnumSet.noneOf(Certification.class);
        linkedSources(storeId).forEach(source -> certs.add(source.certification()));
        store.setBusanFood(certs.contains(Certification.BUSAN_FOOD));
        store.setExemplary(certs.contains(Certification.EXEMPLARY));
        store.setGoodPrice(certs.contains(Certification.GOOD_PRICE));
        store.setKidsCard(certs.contains(Certification.KIDS_CARD));
    }

    @Override
    public void insertSourceRecord(ImportedStoreRecord record, Long storeId, MatchStatus status, BigDecimal confidence,
                                   Instant now) {
        StoreSourceRecordEntity entity = new StoreSourceRecordEntity(record.source().sourceCode(), record.externalKey());
        entity.setStoreId(storeId);
        entity.setMatchStatus(status.name());
        entity.setMatchConfidence(confidence);
        copy(entity, record, now);
        em().persist(entity);
    }

    @Override
    public void updateSourceRecord(long sourceRecordId, ImportedStoreRecord record, Instant now) {
        StoreSourceRecordEntity entity = em().find(StoreSourceRecordEntity.class, sourceRecordId);
        if (entity != null) {
            copy(entity, record, now);
        }
    }

    @Override
    public void touchSourceRecord(long sourceRecordId, Instant now) {
        StoreSourceRecordEntity entity = em().find(StoreSourceRecordEntity.class, sourceRecordId);
        if (entity != null) {
            confirmSeen(entity, now);
        }
    }

    @Override public void markMissing(PublicDataSource source, Set<String> seenKeys) {
        // 반영한 레코드의 확인 시각이 같을 수 있으므로 외부 키로 비교한다.
        var missingIds = em().createQuery("""
                select r.id, r.externalKey from StoreSourceRecordEntity r
                where r.sourceCode = :source and (r.sourceStatus is null or r.sourceStatus <> :missing)
                """, Object[].class).setParameter("source", source.sourceCode())
                .setParameter("missing", SourceRecordStatus.MISSING.name()).getResultList().stream()
                .filter(row -> !seenKeys.contains((String) row[1])).map(row -> (Long) row[0]).toList();
        final int batchSize = 500;
        for (int offset = 0; offset < missingIds.size(); offset += batchSize) {
            em().createQuery("""
                    update StoreSourceRecordEntity r set r.sourceStatus = :missing where r.id in :ids
                    """).setParameter("missing", SourceRecordStatus.MISSING.name())
                    .setParameter("ids", missingIds.subList(offset, Math.min(offset + batchSize, missingIds.size())))
                    .executeUpdate();
        }
    }

    @Override
    public PageResult<SourceRecordDetail> findPendingReviews(PageRequest page) {
        List<String> known = Arrays.stream(PublicDataSource.values()).map(PublicDataSource::sourceCode).toList();
        long total = em().createQuery("""
                        select count(r) from StoreSourceRecordEntity r
                        where r.matchStatus = 'PENDING_REVIEW' and r.sourceCode in :known""", Long.class)
                .setParameter("known", known).getSingleResult();
        List<SourceRecordDetail> rows = em().createQuery("""
                        select r from StoreSourceRecordEntity r
                        where r.matchStatus = 'PENDING_REVIEW' and r.sourceCode in :known
                        order by r.id""", StoreSourceRecordEntity.class)
                .setParameter("known", known)
                .setFirstResult(page.offset()).setMaxResults(page.size())
                .getResultList().stream()
                .map(JpaStoreCatalogRepository::detail)
                .flatMap(Optional::stream)
                .toList();
        return new PageResult<>(rows, page, total);
    }

    @Override
    public Optional<SourceRecordDetail> findSourceRecordById(long sourceRecordId) {
        return Optional.ofNullable(em().find(StoreSourceRecordEntity.class, sourceRecordId))
                .flatMap(JpaStoreCatalogRepository::detail);
    }

    @Override
    public void setSourceRecordLink(long sourceRecordId, Long storeId, MatchStatus status) {
        StoreSourceRecordEntity entity = em().find(StoreSourceRecordEntity.class, sourceRecordId);
        if (entity == null) {
            throw new IllegalStateException("출처 레코드가 없습니다: " + sourceRecordId);
        }
        entity.setStoreId(storeId);
        entity.setMatchStatus(status.name());
        em().flush(); // 같은 트랜잭션의 연결 출처 조회(배지 재계산)에 바로 반영되게 한다.
    }

    @Override
    public Optional<StoreSnapshot> findStoreSnapshot(long storeId) {
        return Optional.ofNullable(em().find(StoreEntity.class, storeId))
                .map(s -> new StoreSnapshot(s.getId(), s.getName(), s.getRoadAddress(), s.getJibunAddress(), s.getPhone(),
                        s.getDeletedAt() != null, linkedSources(storeId)));
    }

    @Override
    public long primarySourceRecordId(long storeId, PublicDataSource source) {
        Long id = em().createQuery("""
                        select min(r.id) from StoreSourceRecordEntity r
                        where r.storeId = :store and r.sourceCode = :source and r.matchStatus = 'LINKED'""", Long.class)
                .setParameter("store", storeId).setParameter("source", source.sourceCode())
                .getSingleResult();
        return id == null ? 0 : id;
    }

    @Override
    public List<SourceRecordDetail> findLinkedRecords(long storeId) {
        return em().createQuery("""
                        select r from StoreSourceRecordEntity r
                        where r.storeId = :store and r.matchStatus = 'LINKED' order by r.id""", StoreSourceRecordEntity.class)
                .setParameter("store", storeId)
                .getResultList().stream()
                .map(JpaStoreCatalogRepository::detail)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public void moveStoreReferences(long fromStoreId, long toStoreId) {
        var em = em();
        em.flush();
        // 도메인 간 물리 FK가 없는 논리 참조라 애플리케이션이 같은 트랜잭션에서 옮긴다.
        for (String table : List.of("STORE_SOURCE_RECORD", "MENU_ITEM", "REVIEW")) {
            em.createNativeQuery("UPDATE " + table + " SET store_id = :to WHERE store_id = :from")
                    .setParameter("to", toStoreId).setParameter("from", fromStoreId).executeUpdate();
        }
        moveKeyed(em, "USER_BOOKMARK", "user_id", fromStoreId, toStoreId);
        moveKeyed(em, "STORE_MANAGER", "user_id", fromStoreId, toStoreId);
        moveKeyed(em, "STORE_OVERRIDE", "field_name", fromStoreId, toStoreId);
        em.clear();
    }

    /** {@code (store_id, key)}가 기본키인 표: 대상에 같은 키가 있으면 옮길 쪽을 지우고 나머지를 옮긴다. */
    private static void moveKeyed(EntityManager em, String table, String key, long from, long to) {
        em.createNativeQuery("DELETE FROM " + table + " f WHERE f.store_id = :from AND EXISTS "
                        + "(SELECT 1 FROM " + table + " t WHERE t.store_id = :to AND t." + key + " = f." + key + ")")
                .setParameter("from", from).setParameter("to", to).executeUpdate();
        em.createNativeQuery("UPDATE " + table + " SET store_id = :to WHERE store_id = :from")
                .setParameter("to", to).setParameter("from", from).executeUpdate();
    }

    @Override
    public void hideStore(long storeId, Long hiddenBy, Instant now) {
        StoreEntity store = em().find(StoreEntity.class, storeId);
        if (store != null && store.getDeletedAt() == null) {
            store.setDeletedAt(now);
            store.setDeletedBy(hiddenBy);
            store.setUpdatedAt(now);
        }
    }

    private static Optional<SourceRecordDetail> detail(StoreSourceRecordEntity r) {
        return SourceLink.sourceOf(r.getSourceCode()).map(source -> new SourceRecordDetail(r.getId(), r.getStoreId(), source,
                r.getExternalKey(), MatchStatus.valueOf(r.getMatchStatus()), Optional.ofNullable(r.getMatchConfidence()),
                r.getNormalizedPayload(), r.getLastSeenAt()));
    }

    private Set<OverrideField> overriddenFields(long storeId) {
        Set<OverrideField> fields = EnumSet.noneOf(OverrideField.class);
        em().createQuery("select o.key.fieldName from StoreOverrideEntity o where o.key.storeId = :id", String.class)
                .setParameter("id", storeId)
                .getResultList()
                .forEach(column -> OverrideField.fromColumn(column).ifPresent(fields::add));
        return fields;
    }

    private Set<PublicDataSource> linkedSources(long storeId) {
        Set<PublicDataSource> sources = EnumSet.noneOf(PublicDataSource.class);
        em().createQuery("""
                        select r.sourceCode from StoreSourceRecordEntity r
                        where r.storeId = :id and r.matchStatus = 'LINKED'""", String.class)
                .setParameter("id", storeId)
                .getResultList()
                .forEach(code -> SourceLink.sourceOf(code).ifPresent(sources::add));
        return sources;
    }

    private static void copy(StoreSourceRecordEntity entity, ImportedStoreRecord record, Instant now) {
        entity.setContentHash(record.contentHash());
        entity.setNormalizedPayload(record.normalizedPayload());
        entity.setSourceUpdatedAt(record.sourceUpdatedAt().orElse(null));
        confirmSeen(entity, now);
    }

    private static void confirmSeen(StoreSourceRecordEntity entity, Instant now) {
        entity.setLastSeenAt(now);
        if (SourceRecordStatus.MISSING.name().equals(entity.getSourceStatus())) {
            entity.setSourceStatus(null);
        }
    }

    /** 고른 필드만 출처 값으로 쓴다. 삭제 상태·생성 출처·인증 배지는 건드리지 않는다. */
    private static void write(StoreEntity store, ImportedStoreRecord r, Set<StoreField> fields) {
        for (StoreField field : fields) {
            switch (field) {
                case NAME -> {
                    store.setName(name(r));
                    store.setNormalizedName(normalizedName(r));
                }
                case CATEGORY -> store.setCategoryCode(r.category().name());
                case ADDRESS -> {
                    store.setRoadAddress(StoreText.truncate(StoreText.blankToNull(r.roadAddress()), 255));
                    store.setJibunAddress(StoreText.truncate(StoreText.blankToNull(r.jibunAddress()), 255));
                    r.district().ifPresent(d -> store.setDistrictCode(d.code()));
                }
                case COORDINATES -> r.coordinates().ifPresent(p -> {
                    store.setLatitude(p.latitude());
                    store.setLongitude(p.longitude());
                });
                case PHONE -> store.setPhone(StoreText.truncate(r.phone(), 40));
                case BUSINESS_HOURS -> store.setBusinessHours(StoreText.truncate(r.businessHours(), 150));
                case DESCRIPTION -> store.setDescription(r.description());
                case REPRESENTATIVE_MENU -> store.setRepresentativeMenu(StoreText.truncate(r.representativeMenu(), 200));
                case IMAGE_URL -> store.setImageUrl(StoreText.truncate(r.imageUrl(), 500));
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String name(ImportedStoreRecord r) {
        return StoreText.truncate(r.name(), 150);
    }

    private static String normalizedName(ImportedStoreRecord r) {
        return StoreText.truncate(StoreText.normalizeName(r.name()), 150);
    }

    private EntityManager em() {
        return tx.currentEntityManager();
    }
}
