package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuDraft;
import org.example.rsis.domain.store.ManualStore;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.sync.PublicDataSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 관리자 매장 관리용 저장소 포트. {@link TransactionRunner} 안에서 호출한다. */
public interface AdminStoreRepository {

    /**
     * 관리 목록 한 줄.
     *
     * @param hiddenAt 숨긴 시각(활성 매장이면 빈 값)
     */
    record Row(long id, String name, String district, String address, String category, long menus, long reviews,
               long overrides, List<PublicDataSource> sources, String originType, Optional<Instant> hiddenAt) { }

    /**
     * 편집 화면에 보여 줄 매장. {@code values}는 현재 대표값, {@code overridden}은 관리자 수정 필드다.
     */
    record Editable(long id, String name, String district, String roadAddress, String category, String originType,
                    boolean busanFood, boolean exemplary, boolean goodPrice, boolean kidsCard,
                    Map<OverrideField, String> values, Map<OverrideField, Instant> overridden,
                    Optional<Instant> hiddenAt) { }

    /**
     * @param managerUserId 이 사용자가 매장 관리자({@code STORE_MANAGER})로 지정된 매장만. 빈 값이면 전체
     * @param query         상호·주소 일부(비어 있으면 조건 없음)
     * @param hidden        true면 숨긴 매장만, false면 활성 매장만
     */
    PageResult<Row> search(Optional<Long> managerUserId, String query, boolean hidden, PageRequest page);

    Optional<Editable> find(long storeId);

    boolean manages(long userId, long storeId);

    long register(ManualStore store, long ownerId, Instant now);

    boolean isVisible(long storeId);

    void addMenu(long storeId, MenuDraft draft, Instant now);

    boolean updateMenu(long storeId, long menuId, MenuDraft draft, Instant now);

    boolean deleteMenu(long storeId, long menuId);

    boolean deleteReview(long storeId, long reviewId, long moderatorId, Instant now);

    /** 관리자 수정값을 저장하고 대표값({@code STORE} 컬럼)도 같은 값으로 바꾼다. */
    void putOverride(long storeId, OverrideField field, String value, long updatedBy, Instant now);

    /** 관리자 수정 표시를 지우고 대표값을 주어진 출처 값으로 되돌린다(null이면 비운다). */
    void clearOverride(long storeId, OverrideField field, String sourceValue, Instant now);

    void updateManualField(long storeId, OverrideField field, String value, Instant now);

    void restore(long storeId, Instant now);
}
