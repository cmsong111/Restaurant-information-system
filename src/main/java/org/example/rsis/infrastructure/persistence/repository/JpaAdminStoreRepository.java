package org.example.rsis.infrastructure.persistence.repository;

import jakarta.persistence.EntityManager;
import org.example.rsis.application.port.persistence.AdminStoreRepository;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuDraft;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.ManualStore;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.SourceLink;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.MenuItemEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreOverrideEntity;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** {@link AdminStoreRepository}의 JPA 구현. 매장 관리자({@code STORE_MANAGER})는 Entity가 없어 네이티브 SQL로 읽는다. */
public final class JpaAdminStoreRepository implements AdminStoreRepository {

    private final JpaTransactionRunner tx;

    public JpaAdminStoreRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override
    public PageResult<Row> search(Optional<Long> managerUserId, String query, boolean hidden, PageRequest page) {
        var where = new StringBuilder(hidden ? " WHERE s.deleted_at IS NOT NULL" : " WHERE s.deleted_at IS NULL");
        Map<String, Object> params = new LinkedHashMap<>();
        managerUserId.ifPresent(id -> {
            where.append(" AND EXISTS (SELECT 1 FROM STORE_MANAGER m WHERE m.store_id = s.id AND m.user_id = :manager)");
            params.put("manager", id);
        });
        String q = query == null ? "" : query.strip();
        if (!q.isEmpty()) {
            String normalized = StoreText.normalizeName(q);
            where.append(" AND (").append(normalized.isEmpty() ? "1 = 0" : "s.normalized_name LIKE :name ESCAPE '\\'")
                    .append(" OR LOWER(s.road_address) LIKE :address ESCAPE '\\' OR LOWER(s.jibun_address) LIKE :address ESCAPE '\\')");
            if (!normalized.isEmpty()) {
                params.put("name", "%" + escape(normalized) + "%");
            }
            params.put("address", "%" + escape(q.toLowerCase(Locale.ROOT)) + "%");
        }
        var em = em();
        var count = em.createNativeQuery("SELECT COUNT(*) FROM STORE s" + where);
        params.forEach(count::setParameter);
        long total = ((Number) count.getSingleResult()).longValue();
        var select = em.createNativeQuery("""
                SELECT s.id, s.name, s.district_code, COALESCE(s.road_address, s.jibun_address), s.category_code, s.origin_type,
                       s.deleted_at,
                       (SELECT COUNT(*) FROM MENU_ITEM mi WHERE mi.store_id = s.id),
                       (SELECT COUNT(*) FROM REVIEW r WHERE r.store_id = s.id AND r.deleted_at IS NULL),
                       (SELECT COUNT(*) FROM STORE_OVERRIDE o WHERE o.store_id = s.id)
                FROM STORE s""" + where + (hidden ? " ORDER BY s.deleted_at DESC, s.id" : " ORDER BY s.normalized_name, s.id"));
        params.forEach(select::setParameter);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = select.setFirstResult(page.offset()).setMaxResults(page.size()).getResultList();
        Map<Long, List<PublicDataSource>> sources = linkedSources(rows.stream().map(r -> ((Number) r[0]).longValue()).toList());
        List<Row> items = new ArrayList<>();
        for (Object[] r : rows) {
            long id = ((Number) r[0]).longValue();
            items.add(new Row(id, (String) r[1], district((String) r[2]), (String) r[3], FoodType.fromCode((String) r[4]).label(),
                    ((Number) r[7]).longValue(), ((Number) r[8]).longValue(), ((Number) r[9]).longValue(),
                    sources.getOrDefault(id, List.of()), (String) r[5], instant(r[6])));
        }
        return new PageResult<>(items, page, total);
    }

    @Override
    public Optional<Editable> find(long storeId) {
        StoreEntity s = em().find(StoreEntity.class, storeId);
        if (s == null) {
            return Optional.empty();
        }
        Map<OverrideField, String> values = new EnumMap<>(OverrideField.class);
        putIfNotNull(values, OverrideField.PHONE, s.getPhone());
        putIfNotNull(values, OverrideField.BUSINESS_HOURS, s.getBusinessHours());
        putIfNotNull(values, OverrideField.DESCRIPTION, s.getDescription());
        putIfNotNull(values, OverrideField.IMAGE_URL, s.getImageUrl());
        putIfNotNull(values, OverrideField.REPRESENTATIVE_MENU, s.getRepresentativeMenu());
        Map<OverrideField, Instant> overridden = new EnumMap<>(OverrideField.class);
        em().createQuery("select o from StoreOverrideEntity o where o.key.storeId = :id", StoreOverrideEntity.class)
                .setParameter("id", storeId).getResultList()
                .forEach(o -> OverrideField.fromColumn(o.getKey().fieldName()).ifPresent(f -> overridden.put(f, o.getUpdatedAt())));
        return Optional.of(new Editable(s.getId(), s.getName(), district(s.getDistrictCode()),
                s.getRoadAddress() != null ? s.getRoadAddress() : s.getJibunAddress(), FoodType.fromCode(s.getCategoryCode()).label(),
                s.getOriginType(), s.isBusanFood(), s.isExemplary(), s.isGoodPrice(), s.isKidsCard(), values, overridden,
                Optional.ofNullable(s.getDeletedAt())));
    }

    @Override
    public boolean manages(long userId, long storeId) {
        return ((Number) em().createNativeQuery("SELECT COUNT(*) FROM STORE_MANAGER WHERE user_id = :u AND store_id = :s")
                .setParameter("u", userId).setParameter("s", storeId).getSingleResult()).longValue() > 0;
    }

    @Override
    public long register(ManualStore draft, long ownerId, Instant now) {
        var store = new StoreEntity(draft.name(), StoreText.truncate(StoreText.normalizeName(draft.name()), 150), now);
        store.setOriginType("MANUAL");
        store.setDistrictCode(draft.district().code());
        store.setCategoryCode(draft.category().name());
        store.setRoadAddress(draft.address());
        store.setPhone(draft.phone());
        store.setBusinessHours(draft.hours());
        store.setRepresentativeMenu(draft.representativeMenu());
        draft.coordinates().ifPresent(point -> {
            store.setLatitude(point.latitude());
            store.setLongitude(point.longitude());
        });
        em().persist(store);
        em().createNativeQuery("""
                INSERT INTO STORE_MANAGER (store_id, user_id, manager_role, assigned_by, assigned_at)
                VALUES (:store, :owner, 'OWNER', :owner, :now)
                """).setParameter("store", store.getId()).setParameter("owner", ownerId)
                .setParameter("now", now).executeUpdate();
        return store.getId();
    }

    @Override
    public boolean isVisible(long storeId) {
        var store = em().find(StoreEntity.class, storeId);
        return store != null && store.getDeletedAt() == null;
    }

    @Override
    public void addMenu(long storeId, MenuDraft draft, Instant now) {
        var menu = new MenuItemEntity(storeId, now);
        int last = em().createQuery("select coalesce(max(m.displayOrder), 0) from MenuItemEntity m where m.storeId = :store",
                Integer.class).setParameter("store", storeId).getSingleResult();
        menu.setDisplayOrder(last == Integer.MAX_VALUE ? last : last + 1);
        writeMenu(menu, draft, now);
        em().persist(menu);
    }

    @Override
    public boolean updateMenu(long storeId, long menuId, MenuDraft draft, Instant now) {
        var menu = em().find(MenuItemEntity.class, menuId);
        if (menu == null || menu.getStoreId() != storeId) {
            return false;
        }
        writeMenu(menu, draft, now);
        return true;
    }

    private static void writeMenu(MenuItemEntity menu, MenuDraft draft, Instant now) {
        menu.setName(draft.name());
        menu.setPriceKrw(draft.priceKrw());
        menu.setDescription(draft.description());
        menu.setImageUrl(draft.imageUrl());
        menu.setSignature(draft.signature());
        menu.setUpdatedAt(now);
    }

    @Override
    public boolean deleteMenu(long storeId, long menuId) {
        return em().createQuery("delete from MenuItemEntity m where m.id = :id and m.storeId = :store")
                .setParameter("id", menuId).setParameter("store", storeId).executeUpdate() > 0;
    }

    @Override
    public boolean deleteReview(long storeId, long reviewId, long moderatorId, Instant now) {
        return em().createQuery("""
                update ReviewEntity r set r.deletedAt = :now, r.deletedBy = :moderator, r.updatedAt = :now
                where r.id = :id and r.storeId = :store and r.deletedAt is null
                """).setParameter("now", now).setParameter("moderator", moderatorId)
                .setParameter("id", reviewId).setParameter("store", storeId).executeUpdate() > 0;
    }

    @Override
    public void putOverride(long storeId, OverrideField field, String value, long updatedBy, Instant now) {
        StoreEntity store = requireStore(storeId);
        var key = new StoreOverrideEntity.Key(storeId, field.column());
        StoreOverrideEntity override = em().find(StoreOverrideEntity.class, key);
        boolean created = override == null;
        if (created) {
            override = new StoreOverrideEntity(storeId, field.column());
        }
        override.setFieldValue(value);
        override.setUpdatedBy(updatedBy);
        override.setUpdatedAt(now);
        if (created) {
            em().persist(override);
        }
        write(store, field, value);
        store.setUpdatedAt(now);
    }

    @Override
    public void clearOverride(long storeId, OverrideField field, String sourceValue, Instant now) {
        StoreEntity store = requireStore(storeId);
        StoreOverrideEntity override = em().find(StoreOverrideEntity.class, new StoreOverrideEntity.Key(storeId, field.column()));
        if (override != null) {
            em().remove(override);
        }
        if (field != OverrideField.IMAGE_URL || sourceValue != null) {
            write(store, field, sourceValue); // 출처 사진이 없으면 지금 이미지(대체 이미지 포함)를 지우지 않는다
        }
        store.setUpdatedAt(now);
    }

    @Override
    public void updateManualField(long storeId, OverrideField field, String value, Instant now) {
        StoreEntity store = requireStore(storeId);
        write(store, field, value);
        store.setUpdatedAt(now);
    }

    @Override
    public void restore(long storeId, Instant now) {
        StoreEntity store = requireStore(storeId);
        store.setDeletedAt(null);
        store.setDeletedBy(null);
        store.setUpdatedAt(now);
    }

    private static void write(StoreEntity store, OverrideField field, String value) {
        switch (field) {
            case PHONE -> store.setPhone(StoreText.truncate(value, 40));
            case BUSINESS_HOURS -> store.setBusinessHours(StoreText.truncate(value, 150));
            case DESCRIPTION -> store.setDescription(value);
            case IMAGE_URL -> store.setImageUrl(StoreText.truncate(value, 500));
            case REPRESENTATIVE_MENU -> store.setRepresentativeMenu(StoreText.truncate(value, 200));
        }
    }

    private Map<Long, List<PublicDataSource>> linkedSources(List<Long> ids) {
        Map<Long, List<PublicDataSource>> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        em().createQuery("""
                        select r.storeId, r.sourceCode from StoreSourceRecordEntity r
                        where r.storeId in :ids and r.matchStatus = 'LINKED' order by r.id""", Object[].class)
                .setParameter("ids", ids).getResultList()
                .forEach(row -> SourceLink.sourceOf((String) row[1]).ifPresent(source -> {
                    var list = result.computeIfAbsent((Long) row[0], k -> new ArrayList<>());
                    if (!list.contains(source)) {
                        list.add(source);
                    }
                }));
        return result;
    }

    private StoreEntity requireStore(long storeId) {
        StoreEntity store = em().find(StoreEntity.class, storeId);
        if (store == null) {
            throw new IllegalStateException("매장이 없습니다.");
        }
        return store;
    }

    private static void putIfNotNull(Map<OverrideField, String> map, OverrideField field, String value) {
        if (value != null) {
            map.put(field, value);
        }
    }

    private static String district(String code) {
        return BusanDistrict.fromCode(code).map(BusanDistrict::label).orElse("");
    }

    private static Optional<Instant> instant(Object value) {
        if (value instanceof Instant i) return Optional.of(i);
        if (value instanceof OffsetDateTime o) return Optional.of(o.toInstant());
        if (value instanceof java.sql.Timestamp t) return Optional.of(t.toInstant());
        return Optional.empty();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private EntityManager em() {
        return tx.currentEntityManager();
    }
}
