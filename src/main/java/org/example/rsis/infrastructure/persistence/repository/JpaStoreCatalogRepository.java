package org.example.rsis.infrastructure.persistence.repository;

import jakarta.persistence.EntityManager;
import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.StoreImages;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreOverrideEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreSourceRecordEntity;

import java.time.Instant;
import java.util.EnumSet;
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
                .map(r -> new SourceRecordState(r.getId(), r.getStoreId(), r.getContentHash()));
    }

    @Override
    public long createStore(ImportedStoreRecord record, Instant now) {
        StoreEntity store = new StoreEntity(name(record), normalizedName(record), now);
        store.setCategoryCode(record.category().name());
        applySourceValues(store, record, EnumSet.noneOf(OverrideField.class));
        markSource(store, record.source());
        em().persist(store);
        em().flush();
        if (store.getImageUrl() == null) {
            // 가게 이미지를 주는 API가 없어 고정 seed 무작위 이미지를 넣는다. 관리자가 바꿀 수 있다.
            store.setImageUrl(StoreImages.placeholderFor(store.getId()));
        }
        return store.getId();
    }

    @Override
    public void updateStoreFromSource(long storeId, ImportedStoreRecord record, Set<OverrideField> protectedFields, Instant now) {
        StoreEntity store = em().find(StoreEntity.class, storeId);
        if (store == null || store.getHiddenAt() != null) {
            // 없는 음식점(논리 참조)이나 삭제(숨김)한 음식점은 갱신하지 않는다. 출처 레코드만 갱신된다.
            return;
        }
        store.setName(name(record));
        store.setNormalizedName(normalizedName(record));
        store.setCategoryCode(record.category().name());
        applySourceValues(store, record, protectedFields);
        markSource(store, record.source());
        store.setUpdatedAt(now);
    }

    @Override
    public Set<OverrideField> findOverriddenFields(long storeId) {
        Set<OverrideField> fields = EnumSet.noneOf(OverrideField.class);
        em().createQuery("select o.key.fieldName from StoreOverrideEntity o where o.key.storeId = :id", String.class)
                .setParameter("id", storeId)
                .getResultList()
                .forEach(column -> OverrideField.fromColumn(column).ifPresent(fields::add));
        return fields;
    }

    @Override
    public void insertSourceRecord(ImportedStoreRecord record, long storeId, Instant now) {
        StoreSourceRecordEntity entity = new StoreSourceRecordEntity(record.source().sourceCode(), record.externalKey());
        entity.setStoreId(storeId);
        entity.setMatchStatus("LINKED");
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
            entity.setLastSeenAt(now);
        }
    }

    private static void copy(StoreSourceRecordEntity entity, ImportedStoreRecord record, Instant now) {
        entity.setContentHash(record.contentHash());
        entity.setNormalizedPayload(record.normalizedPayload());
        entity.setSourceUpdatedAt(record.sourceUpdatedAt().orElse(null));
        entity.setLastSeenAt(now);
    }

    /** 공공데이터가 소유한 필드를 반영한다. 관리자 수정 필드는 건너뛴다. 숨김·생성 출처는 건드리지 않는다. */
    private static void applySourceValues(StoreEntity store, ImportedStoreRecord r, Set<OverrideField> skip) {
        store.setRoadAddress(StoreText.truncate(r.roadAddress(), 255));
        store.setJibunAddress(StoreText.truncate(r.jibunAddress(), 255));
        store.setDistrictCode(r.district().map(BusanDistrict::code).orElse(null));
        r.coordinates().ifPresentOrElse(p -> {
            store.setLatitude(p.latitude());
            store.setLongitude(p.longitude());
        }, () -> {
            store.setLatitude(null);
            store.setLongitude(null);
        });
        if (!skip.contains(OverrideField.PHONE)) {
            store.setPhone(StoreText.truncate(r.phone(), 40));
        }
        if (!skip.contains(OverrideField.BUSINESS_HOURS)) {
            store.setBusinessHours(StoreText.truncate(r.businessHours(), 150));
        }
        if (!skip.contains(OverrideField.DESCRIPTION)) {
            store.setDescription(r.description());
        }
        if (!skip.contains(OverrideField.REPRESENTATIVE_MENU)) {
            store.setRepresentativeMenu(StoreText.truncate(r.representativeMenu(), 200));
        }
        if (!skip.contains(OverrideField.IMAGE_URL) && r.imageUrl() != null) {
            // 출처에 이미지가 있을 때만 바꾼다. 출처 이미지가 빠져도 기존 값(대체 이미지 포함)은 지우지 않는다.
            store.setImageUrl(StoreText.truncate(r.imageUrl(), 500));
        }
    }

    private static void markSource(StoreEntity store, PublicDataSource source) {
        switch (source) {
            case BUSAN_FOOD -> store.setBusanFood(true);
            case BUSAN_EXEMPLARY -> store.setExemplary(true);
        }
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
