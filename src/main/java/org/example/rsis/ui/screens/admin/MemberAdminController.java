package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.port.persistence.MemberAdminRepository.Filter;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Store;
import org.example.rsis.application.security.MemberAdminService;
import org.example.rsis.application.security.MemberAdminService.Details;
import org.example.rsis.application.security.MemberAdminService.Directory;
import org.example.rsis.application.security.MemberAdminService.SaveResult;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.account.UserSession.Role;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

public final class MemberAdminController {
    private static final int PAGE_SIZE = 6;
    private static final int PICKER_PAGE_SIZE = 8;
    private static final String READ_ERROR = "정보를 불러오지 못했습니다. 권한과 저장 상태를 확인해 주세요.";

    record Editor(Details original, Role role, List<Store> stores) {
        Editor {
            stores = List.copyOf(stores);
        }

        static Editor from(Details details) {
            return new Editor(details, details.member().role(), details.assignments());
        }

        boolean changed() {
            return role != original.member().role() || !storeIds().equals(original.storeIds());
        }

        Set<Long> storeIds() {
            return stores.stream().map(Store::id).collect(Collectors.toUnmodifiableSet());
        }

        boolean editable() {
            return original.member().active();
        }
    }

    public record State(Directory directory, Editor editor, boolean listing, boolean loading, boolean saving,
                        boolean listFailed, String message, boolean error) {
        public static final State INITIAL = new State(null, null, false, false, false, false, "", false);

        State list(Directory result, boolean busy, boolean failed) {
            return new State(result, editor, busy, loading, saving, failed, message, error);
        }

        State edit(Editor value, boolean loading, boolean saving, String message, boolean error) {
            return new State(directory, value, listing, loading, saving, listFailed, message, error);
        }
    }

    private final StateStore<State> state;
    private final MemberAdminService service;
    private final StateStore<Optional<UserSession>> session;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final RequestGate listGate = RequestGate.forDatabase();
    private final RequestGate detailGate = RequestGate.forDatabase();
    private boolean active;
    private long visit;
    private String query = "";
    private Filter filter = Filter.ALL;
    private int page = 1;
    private Long selected;

    public MemberAdminController(StateStore<State> state, MemberAdminService service,
                                 StateStore<Optional<UserSession>> session, ExecutorService reads, ExecutorService writes) {
        this.state = state;
        this.service = service;
        this.session = session;
        this.reads = reads;
        this.writes = writes;
    }

    Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    void enter() {
        active = true;
        query = "";
        filter = Filter.ALL;
        page = 1;
        selected = null;
        refresh();
    }

    void leave() {
        active = false;
        visit++;
        listGate.cancelCurrent();
        detailGate.cancelCurrent();
        state.update(ignored -> State.INITIAL);
    }

    void search(String query, Filter filter) {
        this.query = query;
        this.filter = filter;
        page = 1;
        refresh();
    }

    void page(int number) {
        page = number;
        refresh();
    }

    void refresh() {
        if (!active) return;
        var user = session.current();
        var request = new PageRequest(page, PAGE_SIZE);
        String term = query;
        Filter group = filter;
        state.update(s -> s.list(s.directory(), true, false));
        read(listGate, () -> service.list(user, term, group, request), result -> {
            page = result.members().request().page();
            state.update(s -> s.list(result, false, false));
            if (selected == null && !result.members().items().isEmpty()) {
                select(result.members().items().get(0).id());
            }
        }, () -> state.update(s -> s.list(s.directory(), false, true)));
    }

    void select(long memberId) {
        if (!active || state.current().saving()) return;
        selected = memberId;
        var user = session.current();
        state.update(s -> s.edit(null, true, false, "", false));
        read(detailGate, () -> service.load(user, memberId).orElseThrow(),
                result -> state.update(s -> s.edit(Editor.from(result), false, false, "", false)),
                () -> state.update(s -> s.edit(null, false, false, READ_ERROR, true)));
    }

    void reloadSelected() {
        if (selected != null) select(selected);
    }

    void changeRole(Role role) {
        edit(e -> new Editor(e.original(), role, e.stores()));
    }

    void add(Store store) {
        edit(e -> {
            if (e.role() == Role.USER || e.stores().stream().anyMatch(existing -> existing.id() == store.id())) {
                return e;
            }
            var stores = new ArrayList<>(e.stores());
            stores.add(store);
            return new Editor(e.original(), e.role(), stores);
        });
    }

    void remove(long id) {
        edit(e -> new Editor(e.original(), e.role(), e.stores().stream().filter(store -> store.id() != id).toList()));
    }

    void revert() {
        edit(e -> Editor.from(e.original()));
    }

    private void edit(UnaryOperator<Editor> operation) {
        var current = state.current();
        if (current.editor() != null && current.editor().editable() && !current.saving()) {
            state.update(s -> s.edit(operation.apply(s.editor()), false, false, "", false));
        }
    }

    void searchStores(RequestGate gate, String query, int page, Consumer<PageResult<Store>> result, Runnable failure) {
        var user = session.current();
        read(gate, () -> service.searchStores(user, query, new PageRequest(page, PICKER_PAGE_SIZE)), result, failure);
    }

    void save() {
        var current = state.current();
        var editor = current.editor();
        if (editor == null || !editor.editable() || !editor.changed() || current.saving()) return;
        var user = session.current();
        long stamp = visit;
        var desired = editor.role() == Role.USER ? Set.<Long>of() : editor.storeIds();
        state.update(s -> s.edit(editor, false, true, "", false));
        try {
            writes.submit(() -> {
                SaveResult result;
                try {
                    result = service.save(user, editor.original(), editor.role(), desired);
                } catch (RuntimeException ex) {
                    SwingUtilities.invokeLater(() -> finish(stamp, user, editor, null));
                    return;
                }
                SwingUtilities.invokeLater(() -> finish(stamp, user, editor, result));
            });
        } catch (RejectedExecutionException ex) {
            finish(stamp, user, editor, null);
        }
    }

    private void finish(long stamp, Optional<UserSession> actor, Editor editor, SaveResult result) {
        long id = editor.original().member().id();
        if (result == SaveResult.SAVED && actor.filter(user -> user.userId() == id).isPresent()) {
            session.current().filter(user -> user.userId() == id && user.role() != editor.role()).ifPresent(user ->
                    session.update(ignored -> Optional.of(new UserSession(id, user.displayName(), editor.role()))));
        }
        if (!active || stamp != visit) return;
        if (result == SaveResult.SAVED) {
            state.update(s -> s.edit(null, true, false, "변경 사항을 저장했습니다.", false));
            var user = session.current();
            read(detailGate, () -> service.load(user, id).orElseThrow(),
                    latest -> state.update(s -> s.edit(Editor.from(latest), false, false, "변경 사항을 저장했습니다.", false)),
                    () -> state.update(s -> s.edit(null, false, false, "저장했습니다. 최신 정보를 다시 불러와 주세요.", true)));
            refresh();
            return;
        }
        String message = result == null ? "저장하지 못했습니다. 권한과 저장 상태를 확인해 주세요." : switch (result) {
            case MEMBER_UNAVAILABLE -> "활성 회원에게만 역할과 매장을 지정할 수 있습니다.";
            case STALE -> "다른 변경 사항이 있습니다. 최신 정보를 다시 불러온 뒤 저장해 주세요.";
            case LAST_SYSTEM_ADMIN -> "마지막 활성 시스템 관리자의 역할은 변경할 수 없습니다.";
            case STORE_UNAVAILABLE -> "새로 배정한 매장 중 숨겨졌거나 존재하지 않는 매장이 있습니다.";
            case ROLE_REQUIRES_NO_STORES -> "일반 회원에게는 담당 매장을 배정할 수 없습니다.";
            case SAVED -> throw new IllegalStateException();
        };
        state.update(s -> s.edit(editor, false, false, message, true));
    }

    private <T> void read(RequestGate gate, Supplier<T> work, Consumer<T> success, Runnable failure) {
        long token = gate.nextToken();
        try {
            gate.track(reads.submit(() -> {
                try {
                    T value = work.get();
                    SwingUtilities.invokeLater(() -> {
                        if (gate.isLatest(token)) success.accept(value);
                    });
                } catch (RuntimeException ex) {
                    SwingUtilities.invokeLater(() -> {
                        if (gate.isLatest(token)) failure.run();
                    });
                }
            }));
        } catch (RejectedExecutionException ex) {
            failure.run();
        }
    }
}
