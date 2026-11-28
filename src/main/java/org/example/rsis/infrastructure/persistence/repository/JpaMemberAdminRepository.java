package org.example.rsis.infrastructure.persistence.repository;

import jakarta.persistence.EntityManager;
import org.example.rsis.application.port.persistence.MemberAdminRepository;
import org.example.rsis.domain.account.UserSession.Role;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.hibernate.Session;
import org.hibernate.query.NativeQuery;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class JpaMemberAdminRepository implements MemberAdminRepository {
    private static final String MEMBERS = """
            SELECT u.id, u.email, u.display_name, u.role, u.status, u.created_at,
                   (SELECT COUNT(*) FROM STORE_MANAGER m WHERE m.user_id = u.id)
            FROM APP_USER u
            """;
    private final JpaTransactionRunner tx;

    public JpaMemberAdminRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override public Counts counts() {
        Object[] row = (Object[]) em().createNativeQuery("""
                SELECT COUNT(*), COUNT(CASE WHEN status = 'ACTIVE' THEN 1 END),
                       COUNT(CASE WHEN status = 'WITHDRAWN' THEN 1 END),
                       COUNT(CASE WHEN status = 'ACTIVE' AND role = 'USER' THEN 1 END),
                       COUNT(CASE WHEN status = 'ACTIVE' AND role = 'STORE_ADMIN' THEN 1 END),
                       COUNT(CASE WHEN status = 'ACTIVE' AND role = 'SYSTEM_ADMIN' THEN 1 END),
                       (SELECT COUNT(*) FROM STORE_MANAGER m JOIN APP_USER a ON a.id = m.user_id
                        WHERE a.status = 'ACTIVE' AND a.role = 'STORE_ADMIN')
                FROM APP_USER
                """).getSingleResult();
        return new Counts(number(row[0]), number(row[1]), number(row[2]), number(row[3]), number(row[4]),
                number(row[5]), number(row[6]));
    }

    @Override public PageResult<Member> search(String query, Filter filter, PageRequest page) {
        String where = " WHERE (:q = '' OR LOCATE(:q, LOWER(u.email)) > 0 OR LOCATE(:q, LOWER(u.display_name)) > 0)"
                + switch (filter) {
                    case ALL -> "";
                    case USER -> " AND u.status = 'ACTIVE' AND u.role = 'USER'";
                    case STORE_ADMIN -> " AND u.status = 'ACTIVE' AND u.role = 'STORE_ADMIN'";
                    case WITHDRAWN -> " AND u.status = 'WITHDRAWN'";
                };
        String pattern = query.strip().toLowerCase(Locale.ROOT);
        long total = number(em().createNativeQuery("SELECT COUNT(*) FROM APP_USER u" + where)
                .setParameter("q", pattern).getSingleResult());
        var rows = rows(MEMBERS + where + """
                 ORDER BY CASE WHEN u.status = 'ACTIVE' AND u.role = 'SYSTEM_ADMIN' THEN 0
                               WHEN u.status = 'ACTIVE' AND u.role = 'STORE_ADMIN' THEN 1
                               WHEN u.status = 'ACTIVE' THEN 2 ELSE 3 END, u.id
                """).setParameter("q", pattern).setFirstResult(page.offset()).setMaxResults(page.size())
                .getResultList();
        return new PageResult<>(rows.stream().map(JpaMemberAdminRepository::member).toList(), page, total);
    }

    @Override public Optional<Member> find(long id) {
        return rows(MEMBERS + " WHERE u.id = :id")
                .setParameter("id", id).getResultList().stream().findFirst().map(JpaMemberAdminRepository::member);
    }

    @Override public List<Store> assignments(long memberId) {
        return rows("""
                SELECT m.store_id, s.name, COALESCE(s.road_address, s.jibun_address), s.category_code,
                       m.manager_role, s.id IS NOT NULL AND s.deleted_at IS NULL
                FROM STORE_MANAGER m LEFT JOIN STORE s ON s.id = m.store_id
                WHERE m.user_id = :id ORDER BY s.normalized_name, m.store_id
                """).setParameter("id", memberId).getResultList().stream()
                .map(JpaMemberAdminRepository::store).toList();
    }

    @Override public PageResult<Store> searchStores(String query, PageRequest page) {
        String where = """
                 FROM STORE s WHERE s.deleted_at IS NULL AND
                 (:q = '' OR LOCATE(:q, LOWER(s.name)) > 0
                 OR LOCATE(:q, LOWER(COALESCE(s.road_address, ''))) > 0
                 OR LOCATE(:q, LOWER(COALESCE(s.jibun_address, ''))) > 0)
                """;
        String pattern = query.strip().toLowerCase(Locale.ROOT);
        long total = number(em().createNativeQuery("SELECT COUNT(*)" + where).setParameter("q", pattern).getSingleResult());
        var rows = rows("""
                SELECT s.id, s.name, COALESCE(s.road_address, s.jibun_address), s.category_code, 'OWNER', TRUE
                """ + where + " ORDER BY s.normalized_name, s.id")
                .setParameter("q", pattern).setFirstResult(page.offset()).setMaxResults(page.size()).getResultList();
        return new PageResult<>(rows.stream().map(JpaMemberAdminRepository::store).toList(), page, total);
    }

    @Override public boolean isAvailableStore(long storeId) {
        var store = em().find(StoreEntity.class, storeId);
        return store != null && store.getDeletedAt() == null;
    }

    @Override public void assign(long memberId, long storeId, long actor, Instant when) {
        em().createNativeQuery("""
                INSERT INTO STORE_MANAGER (store_id, user_id, manager_role, assigned_by, assigned_at)
                VALUES (:store, :member, 'OWNER', :actor, :when)
                """).setParameter("store", storeId).setParameter("member", memberId).setParameter("actor", actor)
                .setParameter("when", when).executeUpdate();
    }

    @Override public void unassign(long memberId, long storeId) {
        em().createNativeQuery("DELETE FROM STORE_MANAGER WHERE store_id = :store AND user_id = :member")
                .setParameter("store", storeId).setParameter("member", memberId).executeUpdate();
    }

    @Override public void changeRole(long memberId, Role role, Instant when) {
        var user = em().find(AppUserEntity.class, memberId);
        user.setRole(role.name());
        user.setUpdatedAt(when);
    }

    private static Member member(Object[] row) {
        boolean withdrawn = "WITHDRAWN".equals(row[4]);
        return new Member(number(row[0]), withdrawn ? "" : (String) row[1], (String) row[2],
                Role.valueOf((String) row[3]), (String) row[4], ((OffsetDateTime) row[5]).toInstant(), number(row[6]));
    }

    private static Store store(Object[] row) {
        return new Store(number(row[0]), row[1] == null ? "존재하지 않는 매장" : (String) row[1],
                row[2] == null ? "" : (String) row[2], FoodType.fromCode((String) row[3]).label(),
                (String) row[4], Boolean.TRUE.equals(row[5]));
    }

    private static long number(Object value) {
        return ((Number) value).longValue();
    }

    private EntityManager em() {
        return tx.currentEntityManager();
    }

    private NativeQuery<Object[]> rows(String sql) {
        return em().unwrap(Session.class).createNativeQuery(sql, Object[].class);
    }
}
