package org.example.rsis.ui.screens.sync;

import org.example.rsis.application.sync.SourceMergeReviewService;
import org.example.rsis.application.sync.SourceMergeReviewService.Candidate;
import org.example.rsis.application.sync.SourceMergeReviewService.Resolution;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 출처 병합 검토 목록. 목록 조회는 DB 조회 실행기, 연결·별도 유지·연결 해제는 DB 쓰기 실행기에서 하고 결과만 EDT로 넘긴다.
 * 처리한 카드는 목록을 다시 읽지 않고 그 자리에서 결과 상태로 바꿔, 방금 한 연결을 바로 되돌릴 수 있게 한다.
 */
public final class MergeReviewController {
    static final int PAGE_SIZE = 5;

    public enum Status { PENDING, WORKING, LINKED, SEPARATED, REJECTED }

    public record Item(Candidate candidate, Status status, Optional<Long> storeId, int linkedSources) {
        Item with(Status status, Optional<Long> storeId, int linkedSources) {
            return new Item(candidate, status, storeId, linkedSources);
        }
    }

    public record State(List<Item> items, int page, int totalPages, long total, boolean loading, boolean failed,
                        Optional<String> message) {
        public static final State INITIAL = new State(List.of(), 1, 0, 0, false, false, Optional.empty());

        public State {
            items = List.copyOf(items);
        }
    }

    private final StateStore<State> state;
    private final SourceMergeReviewService service;
    private final Supplier<Optional<UserSession>> session;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final Consumer<Runnable> toEdt;
    private final Runnable catalogChanged;
    private final RequestGate gate = RequestGate.forDatabase();
    private int pageNumber = 1;

    public MergeReviewController(StateStore<State> state, SourceMergeReviewService service,
                                 Supplier<Optional<UserSession>> session, ExecutorService reads, ExecutorService writes,
                                 Consumer<Runnable> toEdt, Runnable catalogChanged) {
        this.state = state;
        this.service = service;
        this.session = session;
        this.reads = reads;
        this.writes = writes;
        this.toEdt = toEdt;
        this.catalogChanged = catalogChanged;
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public void page(int number) {
        pageNumber = number;
        state.update(old -> new State(old.items(), old.page(), old.totalPages(), old.total(), old.loading(), old.failed(),
                Optional.empty()));
        refresh();
    }

    public void refresh() {
        long token = gate.nextToken();
        var request = new PageRequest(pageNumber, PAGE_SIZE);
        var user = session.get();
        // 처리 실패 문구는 새로 고친 뒤에도 남긴다(다음 작업이나 페이지 이동 때 지운다).
        state.update(old -> new State(old.items(), old.page(), old.totalPages(), old.total(), true, false, old.message()));
        try {
            gate.track(reads.submit(() -> {
                try {
                    var result = service.pending(user, request);
                    toEdt.accept(() -> {
                        if (!gate.isLatest(token)) {
                            return;
                        }
                        if (result.items().isEmpty() && result.request().page() > 1 && result.totalCount() > 0) {
                            page(Math.max(1, result.totalPages())); // 마지막 페이지를 다 처리한 뒤 돌아온 경우
                            return;
                        }
                        var items = result.items().stream()
                                .map(candidate -> new Item(candidate, Status.PENDING, candidate.storeId(), 0)).toList();
                        state.update(old -> new State(items, result.request().page(), result.totalPages(),
                                result.totalCount(), false, false, old.message()));
                    });
                } catch (RuntimeException e) {
                    toEdt.accept(() -> {
                        if (gate.isLatest(token)) {
                            state.update(old -> new State(old.items(), old.page(), old.totalPages(), old.total(),
                                    false, true, Optional.empty()));
                        }
                    });
                }
            }));
        } catch (RejectedExecutionException e) {
            state.update(old -> new State(old.items(), old.page(), old.totalPages(), old.total(), false, true, Optional.empty()));
        }
    }

    public void link(long recordId) {
        Item item = find(recordId).orElse(null);
        if (item == null || item.status() != Status.PENDING || item.candidate().storeId().isEmpty()) {
            return;
        }
        long storeId = item.candidate().storeId().get();
        var user = session.get(); // 세션 상태는 EDT에서만 읽는다
        run(recordId, () -> service.link(user, recordId, storeId));
    }

    public void keepSeparate(long recordId) {
        Item item = find(recordId).orElse(null);
        if (item == null || item.status() != Status.PENDING) {
            return;
        }
        var user = session.get();
        run(recordId, () -> service.keepSeparate(user, recordId));
    }

    public void unlink(long recordId) {
        Item item = find(recordId).orElse(null);
        if (item == null || item.status() != Status.LINKED) {
            return;
        }
        var user = session.get();
        replace(recordId, item.with(Status.WORKING, item.storeId(), item.linkedSources()), Optional.empty());
        submit(() -> {
            service.unlink(user, recordId);
            toEdt.accept(() -> {
                replace(recordId, item.with(Status.PENDING, item.candidate().storeId(), 0), Optional.empty());
                catalogChanged.run();
            });
        }, recordId, item);
    }

    public void leave() {
        gate.cancelCurrent();
    }

    private void run(long recordId, Supplier<Resolution> action) {
        Item item = find(recordId).orElseThrow();
        replace(recordId, item.with(Status.WORKING, item.storeId(), 0), Optional.empty());
        submit(() -> {
            Resolution resolution = action.get();
            toEdt.accept(() -> {
                Status status = switch (resolution.outcome()) {
                    case LINKED -> Status.LINKED;
                    case SEPARATED -> Status.SEPARATED;
                    case REJECTED -> Status.REJECTED;
                };
                replace(recordId, item.with(status, resolution.storeId(), resolution.linkedSources()), Optional.empty());
                state.update(old -> new State(old.items(), old.page(), old.totalPages(), Math.max(0, old.total() - 1),
                        old.loading(), old.failed(), old.message()));
                catalogChanged.run();
            });
        }, recordId, item);
    }

    private void submit(Runnable work, long recordId, Item original) {
        Runnable guarded = () -> {
            try {
                work.run();
            } catch (SecurityException e) {
                toEdt.accept(() -> replace(recordId, original, Optional.of("병합 검토는 시스템 관리자만 할 수 있습니다.")));
            } catch (IllegalStateException e) {
                toEdt.accept(() -> replace(recordId, original,
                        Optional.of("이미 처리됐거나 지금은 연결할 수 없는 후보입니다. 목록을 새로 고칩니다.")));
                toEdt.accept(this::refresh);
            } catch (RuntimeException e) {
                toEdt.accept(() -> replace(recordId, original, Optional.of("처리하지 못했습니다. 잠시 후 다시 시도해 주세요.")));
            }
        };
        try {
            writes.execute(guarded);
        } catch (RejectedExecutionException e) {
            replace(recordId, original, Optional.of("앱을 종료하는 중이라 처리하지 않았습니다."));
        }
    }

    private Optional<Item> find(long recordId) {
        return state.current().items().stream().filter(i -> i.candidate().recordId() == recordId).findFirst();
    }

    private void replace(long recordId, Item item, Optional<String> message) {
        state.update(old -> {
            var items = new ArrayList<Item>(old.items().size());
            for (Item current : old.items()) {
                items.add(current.candidate().recordId() == recordId ? item : current);
            }
            return new State(items, old.page(), old.totalPages(), old.total(), old.loading(), old.failed(), message);
        });
    }
}
