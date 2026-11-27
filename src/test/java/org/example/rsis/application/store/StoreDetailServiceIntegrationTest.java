package org.example.rsis.application.store;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.StoreDetail;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreDetailRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 정해 둔 데이터를 넣은 임시 H2에서 상세·메뉴·리뷰 조회(탈퇴 작성자, 숨긴 리뷰, 관리자 수정 표시)를 검증한다. */
class StoreDetailServiceIntegrationTest {

    @TempDir
    static Path tempDir;

    private static EntityManagerFactory emf;
    private static StoreDetailService service;

    @BeforeAll
    static void seed() throws SQLException {
        AppPaths paths = new AppPaths(tempDir.resolve("db"), tempDir.resolve("home"));
        emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).migrateOnlyUpTo("2").open();
        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", ""); Statement st = c.createStatement()) {
            String now = "TIMESTAMP WITH TIME ZONE '2026-11-27 10:32:00+09:00'";
            st.execute("INSERT INTO STORE (id, name, normalized_name, road_address, district_code, category_code, phone,"
                    + " business_hours, representative_menu, latitude, longitude, image_url, is_exemplary, is_busan_food,"
                    + " created_at, updated_at) VALUES (1, '달맞이 손칼국수', '달맞이손칼국수', '해운대구 달맞이길 18', '26350',"
                    + " 'KOREAN', '051-742-1820', '10:30 ~ 21:00', '바지락 손칼국수', 35.1587000, 129.1804000, NULL, TRUE, TRUE,"
                    + now + ", " + now + ")");
            st.execute("INSERT INTO STORE (id, name, normalized_name, category_code, deleted_at, created_at, updated_at)"
                    + " VALUES (2, '삭제된 가게', '삭제된가게', 'ETC', " + now + ", " + now + ", " + now + ")");
            st.execute("INSERT INTO STORE_OVERRIDE (store_id, field_name, field_value, updated_by, updated_at)"
                    + " VALUES (1, 'business_hours', '10:30 ~ 21:00', 1, " + now + ")");
            st.execute("INSERT INTO STORE_SOURCE_RECORD (store_id, source_code, external_key, last_seen_at, content_hash,"
                    + " normalized_payload) VALUES (1, 'BUSAN_FOOD', '418', " + now + ", 'h', '{}')");
            st.execute("INSERT INTO MENU_ITEM (id, store_id, name, price_krw, is_signature, display_order, created_at, updated_at)"
                    + " VALUES (1, 1, '해물 파전', 16000, FALSE, 2, " + now + ", " + now + "),"
                    + " (2, 1, '바지락 손칼국수', 9500, TRUE, 1, " + now + ", " + now + ")");
            st.execute("INSERT INTO APP_USER (id, email, password_hash, display_name, status, created_at, updated_at) VALUES"
                    + " (10, 'kim', 'x', '김남주', 'ACTIVE', " + now + ", " + now + "),"
                    + " (11, 'gone', 'x', '떠난 사람', 'WITHDRAWN', " + now + ", " + now + ")");
            st.execute("INSERT INTO REVIEW (id, store_id, author_id, title, body, rating, deleted_at, created_at, updated_at) VALUES"
                    + " (1, 1, 10, '최신', 'b', 5, NULL, TIMESTAMP WITH TIME ZONE '2026-11-24 12:00:00+09:00', " + now + "),"
                    + " (2, 1, 11, '탈퇴', 'b', 4, NULL, TIMESTAMP WITH TIME ZONE '2026-11-12 12:00:00+09:00', " + now + "),"
                    + " (3, 1, 99, '계정 없음', 'b', 2, NULL, TIMESTAMP WITH TIME ZONE '2026-10-29 12:00:00+09:00', " + now + "),"
                    + " (4, 1, 10, '숨김', 'b', 1, " + now + ", TIMESTAMP WITH TIME ZONE '2026-11-25 12:00:00+09:00', " + now + "),"
                    + " (5, 1, 10, '가장 오래됨', 'b', 5, NULL, TIMESTAMP WITH TIME ZONE '2026-09-01 12:00:00+09:00', " + now + ")");
        }
        var tx = new JpaTransactionRunner(emf);
        service = new StoreDetailService(tx, new JpaStoreDetailRepository(tx));
    }

    @AfterAll
    static void close() {
        emf.close();
    }

    @Test
    void loadsDetailWithOverridesSourcesMenusAndLatestReviews() {
        var view = service.load(1).orElseThrow();
        StoreDetail store = view.store();

        assertEquals("달맞이 손칼국수", store.name());
        assertEquals(Optional.of(BusanDistrict.HAEUNDAE), store.district());
        assertEquals(Set.of(Certification.EXEMPLARY, Certification.BUSAN_FOOD), store.certifications());
        assertEquals(Set.of(OverrideField.BUSINESS_HOURS), store.overridden());
        assertEquals(1, store.sources().size());
        assertEquals(Optional.of(PublicDataSource.BUSAN_FOOD), store.sources().get(0).source());
        assertEquals("418", store.sources().get(0).externalKey());
        assertTrue(store.coordinates().isPresent());
        assertTrue(store.imageUrl().isEmpty());

        assertEquals(List.of("바지락 손칼국수", "해물 파전"), view.menus().stream().map(MenuItem::name).toList());
        assertEquals("9,500원", view.menus().get(0).priceLabel());
        assertTrue(view.menus().get(0).signature());

        assertEquals(4, view.reviewStats().count(), "숨긴 리뷰는 세지 않는다");
        assertEquals(2, view.reviewStats().countOf(5));
        assertEquals(0, view.reviewStats().countOf(1));
        assertEquals("4.0", view.reviewStats().averageLabel());
        assertEquals(List.of("최신", "탈퇴", "계정 없음"), view.latestReviews().items().stream().map(Review::title).toList());
    }

    @Test
    void withdrawnOrMissingAuthorsShowAsWithdrawnUser() {
        List<Review> reviews = service.reviews(1, ReviewSort.LATEST, 1).items();

        assertEquals(Optional.of("김남주"), reviews.get(0).authorName());
        assertEquals("김", reviews.get(0).authorInitial());
        assertEquals(Review.WITHDRAWN_AUTHOR, reviews.get(1).displayAuthor(), "WITHDRAWN 회원");
        assertEquals(Review.WITHDRAWN_AUTHOR, reviews.get(2).displayAuthor(), "APP_USER에 없는 작성자");
        assertEquals("?", reviews.get(2).authorInitial());
    }

    @Test
    void reviewSortAndPaging() {
        PageResult<Review> desc = service.reviews(1, ReviewSort.RATING_DESC, 1);
        assertEquals(List.of("최신", "가장 오래됨", "탈퇴"), desc.items().stream().map(Review::title).toList());
        assertEquals(2, desc.totalPages());

        PageResult<Review> asc = service.reviews(1, ReviewSort.RATING_ASC, 1);
        assertEquals("계정 없음", asc.items().get(0).title());

        PageResult<Review> second = service.reviews(1, ReviewSort.LATEST, 2);
        assertEquals(List.of("가장 오래됨"), second.items().stream().map(Review::title).toList());
    }

    @Test
    void deletedOrMissingStoreIsEmpty() {
        assertFalse(service.load(2).isPresent());
        assertFalse(service.load(404).isPresent());
    }
}
