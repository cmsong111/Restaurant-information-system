package org.example.rsis.application.store;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.dev.PublicDataFixtures;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanKidsCardResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaAdminStoreRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 시드 DB로 관리자 매장 관리: 권한 범위, 관리자 수정값 저장·재동기화 보호·원본 복원, 숨김·복구. */
class AdminStoreServiceIntegrationTest {

    private static final Optional<UserSession> SYSTEM = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));
    private static final PageRequest PAGE = new PageRequest(1, 20);

    @TempDir
    Path tempDir;
    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private AdminStoreService service;
    private long mulkkong;
    private Optional<UserSession> owner;

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).open();
        tx = new JpaTransactionRunner(emf);
        var catalog = new JpaStoreCatalogRepository(tx);
        service = new AdminStoreService(tx, new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole),
                new JpaAdminStoreRepository(tx), catalog, (source, payload) -> switch (source) {
                    case BUSAN_FOOD -> new BusanFoodResponseParser().parseItem(payload);
                    case BUSAN_EXEMPLARY -> new BusanExemplaryResponseParser().parseItem(payload);
                    case BUSAN_KIDS_CARD -> new BusanKidsCardResponseParser().parseItem(payload);
                }, new DefaultSourcePriority(), Clock.systemUTC());
        mulkkong = tx.readOnly(() -> catalog.findSourceRecord(PublicDataSource.BUSAN_FOOD, "109").orElseThrow().storeId());
        // user2를 매장 관리자로 바꾸고 물꽁식당 하나만 맡긴다.
        sql("UPDATE APP_USER SET role = 'STORE_ADMIN' WHERE id = 2");
        sql("INSERT INTO STORE_MANAGER (store_id, user_id, manager_role, assigned_at) VALUES (" + mulkkong + ", 2, 'OWNER', CURRENT_TIMESTAMP)");
        owner = Optional.of(new UserSession(2, "사장님", UserSession.Role.STORE_ADMIN));
    }

    @AfterEach
    void tearDown() {
        emf.close();
    }

    @Test
    void scopeDependsOnRole() {
        assertEquals(646, service.list(SYSTEM, "", false, PAGE).totalCount());
        assertTrue(service.list(SYSTEM, "물꽁식당", false, PAGE).items().stream().anyMatch(r -> r.id() == mulkkong), "상호로 찾는다");
        var mine = service.list(owner, "", false, PAGE);
        assertEquals(1, mine.totalCount(), "매장 관리자는 맡은 매장만 본다");
        assertEquals(mulkkong, mine.items().get(0).id());
        assertTrue(mine.items().get(0).sources().contains(PublicDataSource.BUSAN_EXEMPLARY));

        long other = service.list(SYSTEM, "", false, PAGE).items().stream().filter(r -> r.id() != mulkkong).findFirst().orElseThrow().id();
        assertThrows(SecurityException.class, () -> service.load(owner, other));
        assertThrows(SecurityException.class, () -> service.list(owner, "", true, PAGE), "숨긴 매장 목록은 시스템 관리자만");
        assertThrows(SecurityException.class, () -> service.hide(owner, mulkkong));
        var user = Optional.of(new UserSession(3, "회원", UserSession.Role.USER));
        assertThrows(SecurityException.class, () -> service.list(user, "", false, PAGE));
    }

    @Test
    void overrideSurvivesResyncAndCanBeRestoredToTheSource() throws Exception {
        var form = service.load(owner, mulkkong).orElseThrow();
        var phone = form.field(OverrideField.PHONE).orElseThrow();
        assertFalse(phone.overridden());
        assertEquals(Optional.of("051-257-3230"), phone.source());
        assertEquals(Optional.of("부산맛집정보"), phone.sourceLabel());

        // 한 줄 입력칸처럼 줄바꿈이 공백으로 바뀐 영업시간은 바뀐 값으로 보지 않는다.
        String flattenedHours = form.field(OverrideField.BUSINESS_HOURS).orElseThrow().value().replaceAll("\\s+", " ");
        var saved = service.save(owner, mulkkong, Map.of(OverrideField.PHONE, "051-000-1234",
                OverrideField.BUSINESS_HOURS, flattenedHours));
        assertFalse(saved.form().field(OverrideField.BUSINESS_HOURS).orElseThrow().overridden());
        assertEquals(1, saved.changed(), "바뀐 칸만 저장한다");
        assertTrue(saved.form().field(OverrideField.PHONE).orElseThrow().overridden());
        assertEquals("051-000-1234", phoneOf(mulkkong));

        // 원본 데이터를 다시 동기화해도 관리자 수정값을 덮어쓰지 않는다.
        var importer = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.systemUTC());
        importer.apply(PublicDataSource.BUSAN_FOOD, PublicDataFixtures.busanFood());
        assertEquals("051-000-1234", phoneOf(mulkkong));

        var restored = service.restoreField(owner, mulkkong, OverrideField.PHONE);
        assertFalse(restored.field(OverrideField.PHONE).orElseThrow().overridden());
        assertEquals("051-257-3230", phoneOf(mulkkong));

        service.save(owner, mulkkong, Map.of(OverrideField.PHONE, "051-000-1234"));
        var sameAsSource = service.save(owner, mulkkong, Map.of(OverrideField.PHONE, "051-257-3230"));
        assertFalse(sameAsSource.form().field(OverrideField.PHONE).orElseThrow().overridden(), "원본과 같은 값이면 원본을 따른다");
    }

    @Test
    void systemAdminHidesAndRestoresStores() {
        service.hide(SYSTEM, mulkkong);
        assertEquals(645, service.list(SYSTEM, "", false, PAGE).totalCount());
        var hidden = service.list(SYSTEM, "", true, PAGE);
        assertEquals(1, hidden.totalCount());
        assertTrue(hidden.items().get(0).hiddenAt().isPresent());

        service.restore(SYSTEM, mulkkong);
        assertEquals(646, service.list(SYSTEM, "", false, PAGE).totalCount());
        assertEquals(0, service.list(SYSTEM, "", true, PAGE).totalCount());
    }

    private String phoneOf(long storeId) {
        return tx.readOnly(() -> (String) tx.currentEntityManager()
                .createNativeQuery("SELECT phone FROM STORE WHERE id = " + storeId).getSingleResult());
    }

    private void sql(String sql) {
        tx.writeTxVoid(() -> tx.currentEntityManager().createNativeQuery(sql).executeUpdate());
    }
}
