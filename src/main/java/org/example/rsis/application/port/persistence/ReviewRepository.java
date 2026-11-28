package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.review.OwnReview;

import java.time.Instant;

public interface ReviewRepository {
    boolean isActiveAuthor(long authorId);
    boolean isVisibleStore(long storeId);
    void insert(long storeId, long authorId, String title, String body, int rating, Instant now);
    PageResult<OwnReview> listOwn(long authorId, PageRequest page);
    boolean updateOwn(long reviewId, long authorId, String title, String body, int rating, Instant now);
    boolean deleteOwn(long reviewId, long authorId, Instant now);
}
