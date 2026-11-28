package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.StoreSummary;

import java.time.Instant;

public interface BookmarkRepository {
    PageResult<StoreSummary> list(long userId, PageRequest page);
    boolean contains(long userId, long storeId);
    boolean save(long userId, long storeId, Instant createdAt);
    void remove(long userId, long storeId);
}
