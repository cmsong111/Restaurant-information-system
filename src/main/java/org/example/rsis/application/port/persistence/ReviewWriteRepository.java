package org.example.rsis.application.port.persistence;

import java.time.Instant;

public interface ReviewWriteRepository {
    boolean isActiveAuthor(long authorId);
    boolean isVisibleStore(long storeId);
    void insert(long storeId, long authorId, String title, String body, int rating, Instant now);
}
