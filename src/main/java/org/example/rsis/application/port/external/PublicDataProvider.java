package org.example.rsis.application.port.external;

import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;

/**
 * 공공데이터 출처 하나. 요청 조립·호출·파싱을 숨기고 공통 페이지 모델만 돌려준다.
 * 새 출처는 이 인터페이스 구현체를 {@code bootstrap}에 등록해 추가하며, 동기화 서비스·화면은 바꾸지 않는다.
 */
public interface PublicDataProvider {

    PublicDataSource source();

    PagingPolicy paging();

    /** 쿼리스트링 없는 호출 주소. {@code SYNC_RUN.request_url}에 기록한다. 공식 게이트웨이가 아니면 예외. */
    String endpoint();

    /** 아직 실행하지 않은 페이지 요청. 키는 요청에만 쓰고 로그·예외에 남기지 않는다. */
    PageCall page(String token, int page, int size);

    /** 저장해 둔 원본({@code normalized_payload})을 이 출처 규칙으로 다시 레코드로 읽는다. */
    ImportedStoreRecord decode(String normalizedPayload);

    /**
     * @param pageSize          한 번에 요청할 건수
     * @param maxRecords        한 번 동기화에서 받을 최대 건수(초과하면 응답 이상으로 본다)
     * @param skipDuplicateKeys 한 동기화 안에서 같은 키가 다시 나오면 건너뛸지(false면 응답 이상으로 실패)
     */
    record PagingPolicy(int pageSize, int maxRecords, boolean skipDuplicateKeys) {
        public PagingPolicy {
            if (pageSize < 1 || maxRecords < 1) {
                throw new IllegalArgumentException("pageSize·maxRecords는 1 이상이어야 합니다.");
            }
        }
    }

    interface PageCall {
        ImportedStorePage execute();
        void cancel();
    }

    /** 호출 실패. 메시지는 고정 분류 문구뿐이다. */
    final class FetchFailure extends RuntimeException {
        private final SyncIssue issue;

        public FetchFailure(SyncIssue issue) {
            super(issue.message());
            this.issue = issue;
        }

        public SyncIssue issue() { return issue; }
    }
}
