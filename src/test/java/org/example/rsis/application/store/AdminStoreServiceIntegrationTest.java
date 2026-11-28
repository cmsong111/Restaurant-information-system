package org.example.rsis.application.store;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.security.MemberAdminService;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Filter;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.dev.PublicDataFixtures;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.menu.MenuDraft;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.ManualStore;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanKidsCardResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaAdminStoreRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaMemberAdminRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreDetailRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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
    private AdminStoreDetailService detail;
    private MemberAdminService members;
    private JpaStoreCatalogRepository catalog;
    private long mulkkong;
    private Optional<UserSession> owner;

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).open();
        tx = new JpaTransactionRunner(emf);
        catalog = new JpaStoreCatalogRepository(tx);
        var repository = new JpaAdminStoreRepository(tx);
        service = new AdminStoreService(tx, new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole),
                repository, catalog, (source, payload) -> switch (source) {
                    case BUSAN_FOOD -> new BusanFoodResponseParser().parseItem(payload);
                    case BUSAN_EXEMPLARY -> new BusanExemplaryResponseParser().parseItem(payload);
                    case BUSAN_KIDS_CARD -> new BusanKidsCardResponseParser().parseItem(payload);
                }, new DefaultSourcePriority(), Clock.systemUTC());
        detail = new AdminStoreDetailService(tx, service, repository, new JpaStoreDetailRepository(tx), Clock.systemUTC());
        members = new MemberAdminService(tx, new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole),
                new JpaMemberAdminRepository(tx), new JpaAccountRepository(tx), Clock.systemUTC());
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

    @Test
    void manualRegistrationAssignsOwnershipAndKeepsStoreOutsidePublicMatching() {
        var draft = new ManualStore("직접 등록 식당", BusanDistrict.SUYEONG, FoodType.KOREAN, "부산 수영구 주소",
                "051-000-0000", "", "", Optional.empty());
        long id = service.register(owner, draft);
        assertEquals("MANUAL", service.list(owner, draft.name(), false, PAGE).items().get(0).originType());
        assertTrue(tx.readOnly(() -> catalog.findStoreState(id).orElseThrow().manual()));
        assertFalse(tx.readOnly(() -> catalog.loadMatchCandidates().stream().anyMatch(candidate -> candidate.storeId() == id)));
        assertTrue(detail.load(owner, id, PAGE).store().sources().isEmpty());
        assertEquals(1, service.save(owner, id, Map.of(OverrideField.PHONE, "")).changed());
        assertTrue(detail.load(owner, id, PAGE).store().phone().isEmpty());
        var user = Optional.of(new UserSession(3, "회원", UserSession.Role.USER));
        assertThrows(SecurityException.class, () -> service.register(user, draft));
    }

    @Test
    void menuWritesAndReviewModerationAreScopedToTheVisibleOwnedStore() {
        long id = service.register(owner, new ManualStore("관리 테스트 매장", BusanDistrict.SUYEONG, FoodType.KOREAN,
                "부산 수영구 주소", null, null, null, Optional.empty()));
        var draft = new MenuDraft("비빔밥", 9000, "설명", null, true);
        detail.saveMenu(owner, id, null, draft);
        long menuId = detail.load(owner, id, PAGE).menus().get(0).id();
        assertThrows(IllegalStateException.class, () -> detail.saveMenu(owner, mulkkong, menuId, draft));
        assertThrows(IllegalStateException.class, () -> detail.deleteMenu(owner, mulkkong, menuId));
        detail.saveMenu(SYSTEM, id, menuId, new MenuDraft("돌솥비빔밥", 10000, null, null, false));
        var savedMenu = detail.load(owner, id, PAGE).menus().get(0);
        assertEquals("돌솥비빔밥", savedMenu.name());
        assertEquals(10000, savedMenu.priceKrw());
        detail.deleteMenu(owner, id, menuId);
        assertTrue(detail.load(owner, id, PAGE).menus().isEmpty());

        sql("""
                INSERT INTO REVIEW (store_id, author_id, title, body, rating, created_at, updated_at)
                VALUES (%d, 3, '리뷰 제목', '리뷰 본문', 5, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """.formatted(id));
        var review = detail.load(owner, id, PAGE).reviews().items().get(0);
        assertThrows(IllegalStateException.class, () -> detail.deleteReview(owner, mulkkong, review.id()));
        detail.deleteReview(owner, id, review.id());
        var moderated = detail.load(owner, id, new PageRequest(2, 1));
        assertTrue(moderated.reviews().isEmpty());
        assertEquals(1, moderated.reviews().request().page());
        assertEquals(0, moderated.rating().count());
        assertEquals(2L, tx.readOnly(() -> ((Number) tx.currentEntityManager()
                .createNativeQuery("SELECT deleted_by FROM REVIEW WHERE id = :id AND deleted_at IS NOT NULL")
                .setParameter("id", review.id()).getSingleResult()).longValue()));

        long other = service.list(SYSTEM, "", false, PAGE).items().stream()
                .filter(row -> row.id() != mulkkong && row.id() != id).findFirst().orElseThrow().id();
        assertThrows(SecurityException.class, () -> detail.load(owner, other, PAGE));
        assertThrows(SecurityException.class, () -> detail.saveMenu(owner, other, null, draft));
        service.hide(SYSTEM, id);
        assertThrows(IllegalStateException.class, () -> detail.load(SYSTEM, id, PAGE));
        assertThrows(IllegalStateException.class, () -> detail.saveMenu(SYSTEM, id, null, draft));
    }

    @Test
    void roleAndMultipleAssignmentsGrantAndRevokeRealStoreAccess() {
        var ordinary = Optional.of(new UserSession(3, "회원", UserSession.Role.USER));
        var promoted = Optional.of(new UserSession(3, "회원", UserSession.Role.STORE_ADMIN));
        var baseline = members.load(SYSTEM, 3).orElseThrow();
        var first = members.searchStores(SYSTEM, "물꽁식당", PAGE).items().stream()
                .filter(store -> store.id() == mulkkong).findFirst().orElseThrow();
        long other = service.list(SYSTEM, "", false, PAGE).items().stream()
                .filter(row -> row.id() != mulkkong).findFirst().orElseThrow().id();
        assertThrows(SecurityException.class, () -> members.list(owner, "", Filter.ALL, PAGE));
        assertThrows(SecurityException.class, () -> members.save(ordinary, baseline, UserSession.Role.STORE_ADMIN, Set.of(first.id())));
        assertEquals(MemberAdminService.SaveResult.STORE_UNAVAILABLE,
                members.save(SYSTEM, baseline, UserSession.Role.STORE_ADMIN, Set.of(Long.MAX_VALUE, first.id())));
        assertEquals(UserSession.Role.USER, members.load(SYSTEM, 3).orElseThrow().member().role());
        assertTrue(members.load(SYSTEM, 3).orElseThrow().storeIds().isEmpty());

        assertEquals(MemberAdminService.SaveResult.SAVED,
                members.save(SYSTEM, baseline, UserSession.Role.STORE_ADMIN, Set.of(first.id(), other)));
        assertEquals(Set.of(first.id(), other), members.load(SYSTEM, 3).orElseThrow().storeIds());
        assertEquals(2, members.list(SYSTEM, "", Filter.STORE_ADMIN, PAGE).counts().storeAdmins());
        assertEquals(2, service.list(promoted, "", false, PAGE).totalCount());
        detail.load(promoted, first.id(), PAGE);
        assertEquals(MemberAdminService.SaveResult.STALE,
                members.save(SYSTEM, baseline, UserSession.Role.USER, Set.of()));

        assertEquals(MemberAdminService.SaveResult.SAVED, members.save(SYSTEM, members.load(SYSTEM, 3).orElseThrow(),
                UserSession.Role.STORE_ADMIN, Set.of(other)));
        assertEquals(1, service.list(promoted, "", false, PAGE).totalCount());
        assertThrows(SecurityException.class, () -> detail.saveMenu(promoted, first.id(), null,
                new MenuDraft("테스트", 1000, null, null, false)));
        assertEquals(MemberAdminService.SaveResult.SAVED, members.save(SYSTEM, members.load(SYSTEM, 3).orElseThrow(),
                UserSession.Role.USER, Set.of()));
        assertTrue(members.load(SYSTEM, 3).orElseThrow().storeIds().isEmpty());
        assertThrows(SecurityException.class, () -> service.list(promoted, "", false, PAGE));
    }

    @Test
    void withdrawnAccountsAndLastActiveSystemAdminCannotBeChanged() {
        var admin = members.load(SYSTEM, 1).orElseThrow();
        assertEquals(MemberAdminService.SaveResult.LAST_SYSTEM_ADMIN,
                members.save(SYSTEM, admin, UserSession.Role.USER, Set.of()));
        sql("UPDATE APP_USER SET status = 'WITHDRAWN' WHERE id = 3");
        var withdrawn = members.list(SYSTEM, "", Filter.WITHDRAWN, PAGE).members().items();
        assertEquals(1, withdrawn.size());
        assertEquals("", withdrawn.get(0).login());
        assertEquals(MemberAdminService.SaveResult.MEMBER_UNAVAILABLE,
                members.save(SYSTEM, members.load(SYSTEM, 3).orElseThrow(), UserSession.Role.SYSTEM_ADMIN, Set.of()));

        assertEquals(MemberAdminService.SaveResult.SAVED, members.save(SYSTEM, members.load(SYSTEM, 4).orElseThrow(),
                UserSession.Role.SYSTEM_ADMIN, Set.of()));
        assertEquals(MemberAdminService.SaveResult.SAVED, members.save(SYSTEM, admin, UserSession.Role.USER, Set.of()));
        assertThrows(SecurityException.class, () -> members.list(SYSTEM, "", Filter.ALL, PAGE));
    }

    private String phoneOf(long storeId) {
        return tx.readOnly(() -> (String) tx.currentEntityManager()
                .createNativeQuery("SELECT phone FROM STORE WHERE id = " + storeId).getSingleResult());
    }

    private void sql(String sql) {
        tx.writeTxVoid(() -> tx.currentEntityManager().createNativeQuery(sql).executeUpdate());
    }
}
