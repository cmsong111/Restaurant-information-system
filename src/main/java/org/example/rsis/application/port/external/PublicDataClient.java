package org.example.rsis.application.port.external;

import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;

public interface PublicDataClient {
    String endpoint(PublicDataSource source);
    PageCall page(PublicDataSource source, String token, int page, int size);

    interface PageCall {
        ImportedStorePage execute();
        void cancel();
    }

    final class FetchFailure extends RuntimeException {
        private final SyncIssue issue;

        public FetchFailure(SyncIssue issue) {
            super(issue.message());
            this.issue = issue;
        }

        public SyncIssue issue() { return issue; }
    }
}
