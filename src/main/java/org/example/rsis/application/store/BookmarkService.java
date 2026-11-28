package org.example.rsis.application.store;

import org.example.rsis.application.port.persistence.BookmarkRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.StoreSummary;

import java.time.Clock;

public final class BookmarkService {
    private final TransactionRunner transactions;
    private final BookmarkRepository bookmarks;
    private final Clock clock;

    public BookmarkService(TransactionRunner transactions, BookmarkRepository bookmarks, Clock clock) {
        this.transactions = transactions;
        this.bookmarks = bookmarks;
        this.clock = clock;
    }

    public PageResult<StoreSummary> list(UserSession user, PageRequest page) {
        return transactions.readOnly(() -> {
            var result = bookmarks.list(user.userId(), page);
            if (page.page() > result.totalPages()) {
                return bookmarks.list(user.userId(), new PageRequest(result.totalPages(), page.size()));
            }
            return result;
        });
    }

    public boolean contains(UserSession user, long storeId) {
        return transactions.readOnly(() -> bookmarks.contains(user.userId(), storeId));
    }

    /** 요청한 상태를 저장한다. 조회할 수 없는 매장을 추가하려는 경우 false를 반환한다. */
    public boolean setSaved(UserSession user, long storeId, boolean saved) {
        return transactions.writeTx(() -> {
            if (saved) {
                return bookmarks.save(user.userId(), storeId, clock.instant());
            }
            bookmarks.remove(user.userId(), storeId);
            return true;
        });
    }
}
