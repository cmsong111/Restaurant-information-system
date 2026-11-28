package org.example.rsis.application.sync;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanKidsCardResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 시드 DB에서 두 매장을 합친다: 참조 이전, 중복 즐겨찾기 정리, 빈 칸만 채우기, 숨김, 배지 재계산, 재동기화 안정성. */
class StoreMergeServiceIntegrationTest {

    private static final Optional<UserSession> ADMIN = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");

    @TempDir
    Path tempDir;
    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private StoreMergeService merger;
    private long keep;
    private long remove;

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).open();
        tx = new JpaTransactionRunner(emf);
        merger = new StoreMergeService(tx, new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole),
                new JpaStoreCatalogRepository(tx), (source, payload) -> switch (source) {
                    case BUSAN_FOOD -> new BusanFoodResponseParser().parseItem(payload);
                    case BUSAN_EXEMPLARY -> new BusanExemplaryResponseParser().parseItem(payload);
                    case BUSAN_KIDS_CARD -> new BusanKidsCardResponseParser().parseItem(payload);
                }, new DefaultSourcePriority(), Clock.fixed(NOW, ZoneOffset.UTC));
        // 부산맛집만 연결된 매장과 모범음식점만 연결된 매장 하나씩
        keep = number("""
                SELECT MIN(s.id) FROM STORE s WHERE s.is_busan_food AND NOT s.is_exemplary AND s.business_hours IS NOT NULL
                AND EXISTS (SELECT 1 FROM MENU_ITEM m WHERE m.store_id = s.id)""");
        remove = number("""
                SELECT MIN(s.id) FROM STORE s WHERE s.is_exemplary AND NOT s.is_busan_food
                AND EXISTS (SELECT 1 FROM REVIEW r WHERE r.store_id = s.id)""");
        sql("UPDATE STORE SET phone = NULL WHERE id = " + keep);
        sql("INSERT INTO USER_BOOKMARK (user_id, store_id, created_at) VALUES (2, " + keep + ", CURRENT_TIMESTAMP)");
        sql("INSERT INTO USER_BOOKMARK (user_id, store_id, created_at) VALUES (2, " + remove + ", CURRENT_TIMESTAMP)");
        sql("INSERT INTO USER_BOOKMARK (user_id, store_id, created_at) VALUES (3, " + remove + ", CURRENT_TIMESTAMP)");
    }

    @AfterEach
    void tearDown() {
        emf.close();
    }

    @Test
    void mergeMovesEverythingAndFillsOnlyBlanks() throws Exception {
        String keptName = store(keep).getName();
        String keptHours = store(keep).getBusinessHours();
        long menus = number("SELECT COUNT(*) FROM MENU_ITEM WHERE store_id IN (" + keep + ", " + remove + ")");
        long reviews = number("SELECT COUNT(*) FROM REVIEW WHERE store_id IN (" + keep + ", " + remove + ")");
        long records = number("SELECT COUNT(*) FROM STORE_SOURCE_RECORD WHERE store_id IN (" + keep + ", " + remove + ")");

        var result = merger.merge(ADMIN, keep, remove);

        assertEquals(keep, result.keptStoreId());
        assertTrue(result.linkedSources() >= 2);
        assertEquals(menus, number("SELECT COUNT(*) FROM MENU_ITEM WHERE store_id = " + keep));
        assertEquals(reviews, number("SELECT COUNT(*) FROM REVIEW WHERE store_id = " + keep));
        assertEquals(records, number("SELECT COUNT(*) FROM STORE_SOURCE_RECORD WHERE store_id = " + keep));
        assertEquals(2, number("SELECT COUNT(*) FROM USER_BOOKMARK WHERE store_id = " + keep), "같은 사용자의 즐겨찾기는 하나만 남는다");
        assertEquals(0, number("SELECT COUNT(*) FROM USER_BOOKMARK WHERE store_id = " + remove));

        StoreEntity kept = store(keep);
        assertEquals(keptName, kept.getName(), "남길 매장의 대표값은 바꾸지 않는다");
        assertEquals(keptHours, kept.getBusinessHours());
        assertNotNull(kept.getPhone(), "빈 전화번호는 합친 매장의 출처 값으로 채운다");
        assertTrue(kept.isBusanFood() && kept.isExemplary(), "연결된 출처의 배지가 모두 켜진다");
        StoreEntity hidden = store(remove);
        assertNotNull(hidden.getDeletedAt(), "합쳐진 매장은 숨긴다");
        assertTrue(!hidden.isExemplary() && !hidden.isBusanFood());

        var importer = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.fixed(NOW, ZoneOffset.UTC));
        var resync = importer.apply(PublicDataSource.BUSAN_EXEMPLARY, org.example.rsis.dev.PublicDataFixtures.exemplary());
        assertEquals(0, resync.inserted() + resync.linked() + resync.pending(), "옮긴 출처 레코드로 식별되어 매장이 되살아나지 않는다");
    }

    @Test
    void onlySystemAdminCanMergeAndNotIntoItself() {
        assertThrows(SecurityException.class,
                () -> merger.merge(Optional.of(new UserSession(2, "회원", UserSession.Role.USER)), keep, remove));
        assertThrows(IllegalArgumentException.class, () -> merger.merge(ADMIN, keep, keep));
    }

    private StoreEntity store(long id) {
        return tx.readOnly(() -> tx.currentEntityManager().find(StoreEntity.class, id));
    }

    private long number(String sql) {
        return tx.readOnly(() -> ((Number) tx.currentEntityManager().createNativeQuery(sql).getSingleResult()).longValue());
    }

    private void sql(String sql) {
        tx.writeTxVoid(() -> tx.currentEntityManager().createNativeQuery(sql).executeUpdate());
    }
}
