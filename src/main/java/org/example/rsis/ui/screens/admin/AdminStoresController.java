package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.port.persistence.AdminStoreRepository.Row;
import org.example.rsis.application.store.AdminStoreService;
import org.example.rsis.application.store.AdminStoreService.StoreForm;
import org.example.rsis.application.sync.StoreMergeService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.ManualStore;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 관리자 매장 관리 화면 상태. 목록·편집 조회는 DB 조회 실행기, 저장·숨김·복구·병합은 DB 쓰기 실행기에서 하고 결과만 EDT로 넘긴다.
 * 늦게 도착한 목록 응답은 요청 번호로 버린다. 세션은 EDT에서 미리 읽어 넘긴다.
 */
public final class AdminStoresController {
    static final int PAGE_SIZE = 8;

    public record State(String query, boolean hidden, PageResult<Row> page, boolean listLoading, boolean listFailed,
                        Optional<Long> selected, Optional<StoreForm> form, boolean formLoading, boolean saving,
                        String message, boolean error) {
        public static final State INITIAL = new State("", false, new PageResult<>(List.of(), new PageRequest(1, PAGE_SIZE), 0),
                false, false, Optional.empty(), Optional.empty(), false, false, "", false);

        State list(PageResult<Row> page, boolean loading, boolean failed) {
            return new State(query, hidden, page, loading, failed, selected, form, formLoading, saving, message, error);
        }

        State form(Optional<Long> selected, Optional<StoreForm> form, boolean loading, boolean saving, String message, boolean error) {
            return new State(query, hidden, page, listLoading, listFailed, selected, form, loading, saving, message, error);
        }
    }

    private final StateStore<State> state;
    private final AdminStoreService service;
    private final StoreMergeService merger;
    private final Supplier<Optional<UserSession>> session;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final Consumer<Runnable> toEdt;
    private final Runnable catalogChanged;
    private final RequestGate listGate = RequestGate.forDatabase();
    private final RequestGate formGate = RequestGate.forDatabase();
    private int pageNumber = 1;
    private Optional<UserSession> previousSession = Optional.empty();
    private boolean active;

    public AdminStoresController(StateStore<State> state, AdminStoreService service, StoreMergeService merger,
                                 Supplier<Optional<UserSession>> session, ExecutorService reads, ExecutorService writes,
                                 Consumer<Runnable> toEdt, Runnable catalogChanged) {
        this.state = state;
        this.service = service;
        this.merger = merger;
        this.session = session;
        this.reads = reads;
        this.writes = writes;
        this.toEdt = toEdt;
        this.catalogChanged = catalogChanged;
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public void enter() {
        active = true;
        var user = session.get();
        if (!user.equals(previousSession)) {
            previousSession = user;
            pageNumber = 1;
            state.update(ignored -> State.INITIAL);
        }
        refresh();
        state.current().selected().ifPresent(this::select);
    }

    public void leave() {
        active = false;
        listGate.cancelCurrent();
        formGate.cancelCurrent();
    }

    public void search(String query) {
        pageNumber = 1;
        state.update(s -> new State(query == null ? "" : query.strip(), s.hidden(), s.page(), s.listLoading(), s.listFailed(),
                s.selected(), s.form(), s.formLoading(), s.saving(), s.message(), s.error()));
        refresh();
    }

    public void showHidden(boolean hidden) {
        if (s().saving()) {
            return;
        }
        formGate.cancelCurrent();
        pageNumber = 1;
        state.update(s -> new State(s.query(), hidden, s.page(), s.listLoading(), s.listFailed(), Optional.empty(),
                Optional.empty(), false, false, "", false));
        refresh();
    }

    public void page(int number) {
        pageNumber = number;
        refresh();
    }

    public void refresh() {
        if (!active) {
            return;
        }
        var user = session.get();
        var current = state.current();
        long token = listGate.nextToken();
        state.update(s -> s.list(s.page(), true, false));
        var request = new PageRequest(pageNumber, PAGE_SIZE);
        submit(reads, listGate, () -> {
            var result = service.list(user, current.query(), current.hidden(), request);
            toEdt.accept(() -> {
                if (listGate.isLatest(token)) {
                    state.update(s -> s.list(result, false, false));
                    if (s().selected().isEmpty() && !result.items().isEmpty()) {
                        select(result.items().get(0).id());
                    }
                }
            });
        }, () -> {
            if (listGate.isLatest(token)) {
                state.update(s -> s.list(s.page(), false, true));
            }
        });
    }

    public void select(long storeId) {
        if (!active || s().saving()) {
            return;
        }
        var user = session.get();
        long token = formGate.nextToken();
        state.update(s -> s.form(Optional.of(storeId), s.form().filter(f -> f.id() == storeId), true, false, "", false));
        submit(reads, formGate, () -> {
            var form = service.load(user, storeId);
            toEdt.accept(() -> {
                if (formGate.isLatest(token)) {
                    state.update(s -> s.form(Optional.of(storeId), form, false, false, "", false));
                }
            });
        }, () -> {
            if (formGate.isLatest(token)) {
                state.update(s -> s.form(Optional.of(storeId), Optional.empty(), false, false, "매장 정보를 불러오지 못했습니다.", true));
            }
        });
    }

    public void save(Map<OverrideField, String> edits) {
        var target = s().form();
        if (target.isEmpty() || s().saving()) {
            return;
        }
        var user = session.get();
        long storeId = target.get().id();
        write(() -> {
            var result = service.save(user, storeId, edits);
            toEdt.accept(() -> {
                state.update(s -> s.form(Optional.of(storeId), Optional.of(result.form()), false, false,
                        result.changed() == 0 ? "바뀐 내용이 없습니다." : "%d개 항목을 저장했습니다. 다음 동기화에서도 유지됩니다.".formatted(result.changed()), false));
                if (result.changed() > 0) {
                    catalogChanged.run();
                    refresh();
                }
            });
        });
    }

    public void register(ManualStore draft, Consumer<String> complete) {
        var user = session.get();
        String error = "매장을 등록하지 못했습니다. 권한과 저장 상태를 확인해 주세요.";
        if (s().saving()) {
            complete.accept(error);
            return;
        }
        submit(writes, null, () -> {
            long id = service.register(user, draft);
            toEdt.accept(() -> {
                catalogChanged.run();
                if (active && user.equals(session.get())) {
                    pageNumber = 1;
                    state.update(s -> new State(draft.name(), false, s.page(), false, false,
                            Optional.of(id), Optional.empty(), false, false, "", false));
                    select(id);
                    refresh();
                }
                complete.accept(null);
            });
        }, () -> complete.accept(error));
    }

    public void restoreField(OverrideField field) {
        var target = s().form();
        if (target.isEmpty() || s().saving()) {
            return;
        }
        var user = session.get();
        long storeId = target.get().id();
        write(() -> {
            var form = service.restoreField(user, storeId, field);
            toEdt.accept(() -> {
                state.update(s -> s.form(Optional.of(storeId), Optional.of(form), false, false, "공공데이터 원본으로 되돌렸습니다.", false));
                catalogChanged.run();
                refresh();
            });
        });
    }

    public void hide() {
        changeVisibility(true);
    }

    public void restore() {
        changeVisibility(false);
    }

    /** 다른 매장(합칠 매장)을 지금 선택한 매장으로 합친다. */
    public void mergeInto(long removeStoreId) {
        var target = s().form();
        if (target.isEmpty() || s().saving()) {
            return;
        }
        var user = session.get();
        long keep = target.get().id();
        write(() -> {
            var result = merger.merge(user, keep, removeStoreId);
            toEdt.accept(() -> {
                state.update(s -> s.form(s.selected(), s.form(), false, false,
                        "매장을 합쳤습니다. 이제 출처 %d곳이 연결되어 있습니다.".formatted(result.linkedSources()), false));
                catalogChanged.run();
                refresh();
                select(keep);
            });
        });
    }

    /** 병합 대상 검색(목록과 같은 규칙, 활성 매장만). 결과는 EDT에서 받는다. */
    public void searchCandidates(String query, Consumer<List<Row>> onResult) {
        var user = session.get();
        submit(reads, null, () -> {
            var rows = service.list(user, query, false, new PageRequest(1, 20)).items().stream()
                    .filter(row -> !"MANUAL".equals(row.originType())).toList();
            toEdt.accept(() -> onResult.accept(rows));
        }, () -> onResult.accept(List.of()));
    }

    private void changeVisibility(boolean hide) {
        var target = s().form();
        if (target.isEmpty() || s().saving()) {
            return;
        }
        var user = session.get();
        long storeId = target.get().id();
        write(() -> {
            if (hide) {
                service.hide(user, storeId);
            } else {
                service.restore(user, storeId);
            }
            toEdt.accept(() -> {
                state.update(s -> s.form(Optional.empty(), Optional.empty(), false, false,
                        hide ? "매장을 숨겼습니다. '숨긴 매장' 탭에서 복구할 수 있습니다." : "매장을 복구했습니다.", false));
                catalogChanged.run();
                refresh();
            });
        });
    }

    private void write(Runnable work) {
        state.update(s -> s.form(s.selected(), s.form(), false, true, "", false));
        submit(writes, null, work, () -> state.update(s -> s.form(s.selected(), s.form(), false, false,
                "처리하지 못했습니다. 권한과 연결 상태를 확인해 주세요.", true)));
    }

    private void submit(ExecutorService executor, RequestGate gate, Runnable work, Runnable onFailureOnEdt) {
        Runnable guarded = () -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                toEdt.accept(onFailureOnEdt);
            }
        };
        try {
            var future = executor.submit(guarded);
            if (gate != null) {
                gate.track(future);
            }
        } catch (RejectedExecutionException e) {
            onFailureOnEdt.run();
        }
    }

    private State s() {
        return state.current();
    }
}
