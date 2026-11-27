package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * 공공데이터 수집 결과를 {@code STORE}·{@code STORE_SOURCE_RECORD}·{@code STORE_OVERRIDE}에 반영하는 쓰기 포트.
 * {@link TransactionRunner#writeTx} 안에서 호출한다.
 */
public interface StoreCatalogRepository {

    /** 출처 레코드의 현재 연결 상태. */
    record SourceRecordState(long id, Long storeId, String contentHash) { }

    Optional<SourceRecordState> findSourceRecord(PublicDataSource source, String externalKey);

    /** 출처 값으로 새 음식점을 만들고 ID를 돌려준다. 출처별 인증 플래그(부산맛집 등재 등)를 켠다. */
    long createStore(ImportedStoreRecord record, Instant now);

    /**
     * 출처 값으로 음식점 대표값을 갱신한다. {@code protectedFields}(관리자 수정)는 건너뛰고,
     * 숨김({@code hidden_at})과 생성 출처는 바꾸지 않는다.
     */
    void updateStoreFromSource(long storeId, ImportedStoreRecord record, Set<OverrideField> protectedFields, Instant now);

    Set<OverrideField> findOverriddenFields(long storeId);

    void insertSourceRecord(ImportedStoreRecord record, long storeId, Instant now);

    /** 내용이 바뀐 출처 레코드의 해시·정규화 값·확인 시각을 갱신한다. */
    void updateSourceRecord(long sourceRecordId, ImportedStoreRecord record, Instant now);

    /** 변경 없이 다시 확인된 레코드의 {@code last_seen_at}만 갱신한다. */
    void touchSourceRecord(long sourceRecordId, Instant now);
}
