package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.MatchStatus;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.StoreField;
import org.example.rsis.domain.sync.StoreMatcher;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 공공데이터 수집 결과를 {@code STORE}·{@code STORE_SOURCE_RECORD}에 반영하는 쓰기 포트. 음식점 1개에 출처 레코드 N개가 붙는다.
 * 어떤 값을 쓸지는 호출자(application·domain)가 정하고, 이 포트는 상태를 읽고 쓰기만 한다.
 * {@link TransactionRunner#writeTx} 안에서 호출한다.
 */
public interface StoreCatalogRepository {

    /** 출처 레코드의 현재 연결 상태. */
    record SourceRecordState(long id, Long storeId, MatchStatus matchStatus, String contentHash) { }

    /**
     * 대표값 결정에 필요한 음식점 상태.
     *
     * @param blank         비어 있는 필드. 고정 seed 대체 이미지는 빈 이미지로 본다
     * @param linkedSources {@code LINKED}로 연결된 출처
     */
    record StoreState(boolean deleted, Set<StoreField> blank, Set<OverrideField> overridden,
                      Set<PublicDataSource> linkedSources, boolean manual) { }

    Optional<SourceRecordState> findSourceRecord(PublicDataSource source, String externalKey);

    /** 공공데이터 매칭 후보와 연결 출처. 숨긴 공공데이터 매장도 포함한다. */
    List<StoreMatcher.Candidate> loadMatchCandidates();

    /** 출처 값으로 새 음식점을 만들고 ID를 돌려준다. 이미지가 없으면 고정 seed 대체 이미지를 넣는다. 인증 배지는 켜지 않는다. */
    long createStore(ImportedStoreRecord record, Instant now);

    Optional<StoreState> findStoreState(long storeId);

    /** {@code fields}에 해당하는 대표값만 출처 값으로 쓴다. 삭제한 음식점은 건드리지 않는다. */
    void writeStoreFields(long storeId, ImportedStoreRecord record, Set<StoreField> fields, Instant now);

    /** {@code LINKED} 출처들의 인증 배지 합집합으로 {@code is_*} 플래그를 다시 계산한다. */
    void refreshCertifications(long storeId);

    /** @param storeId {@link MatchStatus#PENDING_REVIEW}이면 null */
    void insertSourceRecord(ImportedStoreRecord record, Long storeId, MatchStatus status, BigDecimal confidence, Instant now);

    /** 내용이 바뀐 출처 레코드의 해시·정규화 값·확인 시각을 갱신한다. 연결 상태는 바꾸지 않는다. */
    void updateSourceRecord(long sourceRecordId, ImportedStoreRecord record, Instant now);

    /** 변경 없이 확인된 레코드에서 확인 시각과 누락 표시를 갱신한다. */
    void touchSourceRecord(long sourceRecordId, Instant now);

    /** 전체 수집에서 확인되지 않은 해당 출처 레코드에 누락 표시만 남긴다. */
    void markMissing(PublicDataSource source, Set<String> seenKeys);

    // ---- 병합 검토 ----

    /** 출처 레코드 하나. 코드에 없는 출처 코드의 레코드는 돌려주지 않는다. */
    record SourceRecordDetail(long id, Long storeId, PublicDataSource source, String externalKey, MatchStatus matchStatus,
                              Optional<BigDecimal> confidence, String payload, Instant lastSeenAt) { }

    /** 검토 화면에 보여 줄 음식점 요약. */
    record StoreSnapshot(long id, String name, String roadAddress, String jibunAddress, String phone, boolean deleted,
                         Set<PublicDataSource> linkedSources) { }

    /** {@code PENDING_REVIEW} 출처 레코드, 오래된 순. */
    PageResult<SourceRecordDetail> findPendingReviews(PageRequest page);

    Optional<SourceRecordDetail> findSourceRecordById(long sourceRecordId);

    /** 연결 상태만 바꾼다. 해시·원본·확인 시각은 그대로 둔다. */
    void setSourceRecordLink(long sourceRecordId, Long storeId, MatchStatus status);

    Optional<StoreSnapshot> findStoreSnapshot(long storeId);

    // ---- 같은 출처 여러 건 · 매장 병합 ----

    /**
     * 매장에 {@code LINKED}된 그 출처 레코드 중 대표(먼저 연결된 = ID가 가장 작은) 레코드 ID. 없으면 0.
     * 같은 출처가 한 매장에 여럿 붙으면 대표만 대표값을 덮어쓰고 나머지는 빈 칸만 채운다.
     */
    long primarySourceRecordId(long storeId, PublicDataSource source);

    /** 매장에 {@code LINKED}된 출처 레코드(ID 순). */
    List<SourceRecordDetail> findLinkedRecords(long storeId);

    /**
     * 매장을 가리키는 모든 행을 다른 매장으로 옮긴다: 출처 레코드·메뉴·리뷰는 그대로 옮기고, 즐겨찾기·매장 관리자·관리자 수정값은
     * 대상 매장에 같은 키가 이미 있으면 대상 쪽을 남긴다.
     */
    void moveStoreReferences(long fromStoreId, long toStoreId);

    /** 매장을 숨긴다({@code deleted_at}). 숨긴 매장은 재동기화로 되살아나지 않는다. */
    void hideStore(long storeId, Long hiddenBy, Instant now);
}
