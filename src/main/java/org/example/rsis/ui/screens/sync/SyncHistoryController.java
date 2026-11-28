package org.example.rsis.ui.screens.sync;

import org.example.rsis.application.sync.PublicDataSyncService;
import org.example.rsis.application.sync.PublicDataSyncService.History;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import javax.swing.SwingUtilities;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

public final class SyncHistoryController {
    private static final int PAGE_SIZE = 6;

    public record State(Optional<History> history, boolean loading, boolean failed) {
        public static final State INITIAL = new State(Optional.empty(), false, false);
    }

    private final StateStore<State> state;
    private final PublicDataSyncService service;
    private final ExecutorService reads;
    private final RequestGate gate = RequestGate.forDatabase();
    private int pageNumber = 1;

    public SyncHistoryController(StateStore<State> state, PublicDataSyncService service, ExecutorService reads) {
        this.state = state;
        this.service = service;
        this.reads = reads;
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public void page(int number) {
        pageNumber = number;
        refresh();
    }

    public void refresh() {
        long token = gate.nextToken();
        var page = new PageRequest(pageNumber, PAGE_SIZE);
        state.update(old -> new State(old.history(), true, false));
        try {
            gate.track(reads.submit(() -> {
                try {
                    var result = service.history(page);
                    SwingUtilities.invokeLater(() -> {
                        if (gate.isLatest(token)) {
                            state.update(ignored -> new State(Optional.of(result), false, false));
                        }
                    });
                } catch (RuntimeException e) {
                    SwingUtilities.invokeLater(() -> fail(token));
                }
            }));
        } catch (RejectedExecutionException e) {
            fail(token);
        }
    }

    public void leave() {
        gate.cancelCurrent();
    }

    private void fail(long token) {
        if (gate.isLatest(token)) {
            state.update(old -> new State(old.history(), false, true));
        }
    }
}
