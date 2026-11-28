package org.example.rsis.ui.screens.sync;

import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.sync.PublicDataSyncService;
import org.example.rsis.application.sync.PublicDataSyncService.Phase;
import org.example.rsis.application.sync.PublicDataSyncService.Progress;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncRun;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 데이터 동기화 화면: 등록된 출처마다 카드 1개, 아래에 모든 출처의 실행 이력. */
public final class DataSyncScreen implements ScreenLifecycle, ThemeAware {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Seoul"));

    private final ScrollColumn root = new ScrollColumn();
    private final JScrollPane scroll = new JScrollPane(root, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel title = new JLabel("데이터 동기화");
    private final JLabel historyTitle = new JLabel("동기화 이력");
    private final Pagination pagination;
    private final JPanel historyRows = column();
    private final CardPanel history;
    private final StatePanel historyState;
    private final List<SourceCard> cards = new ArrayList<>();
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private final StateStore<Optional<UserSession>> session;
    private final StateStore<SyncBoard> board;
    private final SyncHistoryController historyController;
    private AppTheme theme;
    private SyncHistoryController.State currentHistory = SyncHistoryController.State.INITIAL;

    public DataSyncScreen(AppTheme theme, StateStore<Optional<UserSession>> session, StateStore<SyncBoard> board,
                          PublicDataSyncService sync, SyncHistoryController historyController, Runnable openSettings) {
        this.theme = theme;
        this.session = session;
        this.board = board;
        this.historyController = historyController;
        pagination = new Pagination(theme);
        pagination.onPageSelected(historyController::page);
        historyState = new StatePanel(theme);
        history = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);

        var historyHeader = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        historyHeader.setOpaque(false);
        historyHeader.add(historyTitle, BorderLayout.CENTER);
        historyHeader.add(pagination, BorderLayout.EAST);
        history.add(historyHeader, BorderLayout.NORTH);
        var historyBody = column();
        add(historyBody, historyState, AppMetrics.SPACE_SM);
        add(historyBody, historyRows, 0);
        history.add(historyBody, BorderLayout.CENTER);

        root.setLayout(new BorderLayout(0, AppMetrics.SPACE_XL));
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(title, BorderLayout.NORTH);
        var sections = column();
        for (PublicDataSource source : sync.sources()) {
            var card = new SourceCard(source, theme, sync, openSettings);
            cards.add(card);
            add(sections, card.card, AppMetrics.SPACE_LG);
        }
        add(sections, history, 0);
        root.add(sections, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        applyTheme(theme);
    }

    @Override public JComponent component() { return scroll; }

    @Override public void onEnter(ScreenRoute route) {
        historyController.refresh();
        subscriptions.add(historyController.subscribe(this::renderHistory));
        subscriptions.add(session.subscribe(value -> value, value -> cards.forEach(c -> c.render(board.current().of(c.source)))));
        for (SourceCard card : cards) {
            subscriptions.add(board.subscribe(value -> value.of(card.source), value -> {
                Progress previous = card.previous;
                if (previous != null && (previous.runId() != value.runId() || (previous.running() && !value.running()))) {
                    historyController.page(1);
                }
                card.previous = value;
                card.render(value);
            }));
        }
    }

    @Override public void onLeave() {
        subscriptions.close();
        historyController.leave();
        cards.forEach(SourceCard::leave);
    }

    private void renderHistory(SyncHistoryController.State state) {
        currentHistory = state;
        var result = state.history();
        Map<PublicDataSource, Instant> last = result.map(PublicDataSyncService.History::lastSuccess).orElse(Map.of());
        String fallback = state.loading() && result.isEmpty() ? "확인 중" : "기록 없음";
        cards.forEach(card -> card.lastSuccess.setText("마지막 성공 · "
                + Optional.ofNullable(last.get(card.source)).map(TIME::format).orElse(fallback)));
        historyRows.removeAll();
        result.ifPresent(summary -> {
            var page = summary.runs();
            for (SyncRun item : page.items()) {
                add(historyRows, rowFor(item), AppMetrics.SPACE_XS);
            }
            pagination.setPage(page.request().page(), page.totalPages(), page.totalCount());
        });
        boolean hasItems = result.filter(h -> !h.runs().isEmpty()).isPresent();
        pagination.setVisible(result.filter(h -> h.runs().totalPages() > 1).isPresent());
        historyState.setVisible(state.failed() || state.loading() || !hasItems);
        if (state.failed()) {
            historyState.show(StatePanel.Kind.ERROR, "동기화 이력을 불러오지 못했습니다", "",
                    "다시 시도", historyController::refresh);
        } else if (state.loading()) {
            historyState.show(StatePanel.Kind.LOADING, "동기화 이력을 불러오는 중", "", null, null);
        } else if (!hasItems) {
            historyState.show(StatePanel.Kind.EMPTY, "아직 동기화 이력이 없습니다",
                    "실행 결과와 추가·갱신 건수가 여기에 표시됩니다.", null, null);
        }
        root.revalidate();
        root.repaint();
    }

    private JPanel rowFor(SyncRun item) {
        var row = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, AppMetrics.SPACE_XS));
        row.setBackground(theme.palette().surface().subtle());
        row.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_SM, AppMetrics.SPACE_MD,
                AppMetrics.SPACE_SM, AppMetrics.SPACE_MD));
        var meta = row();
        meta.add(label("#" + item.id(), true));
        meta.add(label(item.sourceLabel(), false));
        meta.add(switch (item.status()) {
            case RUNNING -> new Badge("진행 중", Badge.Tone.INFO, theme);
            case SUCCESS -> new Badge("완료", Badge.Tone.SUCCESS, theme);
            case PARTIAL_SUCCESS -> new Badge("부분 성공", Badge.Tone.WARNING, theme);
            case FAILED -> new Badge("실패", Badge.Tone.ERROR, theme);
            case CANCELLED -> new Badge("취소", Badge.Tone.WARNING, theme);
        });
        row.add(meta, BorderLayout.WEST);
        JLabel detail = label(item.error().orElseGet(() -> item.status() == SyncRun.Status.RUNNING
                ? "페이지 수집 또는 반영 중" : counts(item.counts())), false);
        detail.setToolTipText(detail.getText());
        row.add(detail, BorderLayout.CENTER);
        var time = label(TIME.format(item.startedAt()), false);
        time.setToolTipText(item.finishedAt().map(end -> "종료 " + TIME.format(end)).orElse(item.endpoint()));
        row.add(time, BorderLayout.EAST);
        return row;
    }

    private JLabel label(String text, boolean accent) {
        var result = new JLabel(text);
        result.setFont(theme.type().caption().font());
        result.setForeground(accent ? theme.palette().text().accent() : theme.palette().text().secondary());
        return result;
    }

    private static String counts(SyncRun.Counts counts) {
        return "추가 %,d · 갱신 %,d · 변경 없음 %,d · 실패 %,d".formatted(
                counts.inserted(), counts.updated(), counts.unchanged(), counts.failed());
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var palette = theme.palette();
        root.setBackground(palette.surface().canvas());
        scroll.getViewport().setBackground(palette.surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(palette.text().primary());
        historyTitle.setFont(theme.type().heading().font());
        historyTitle.setForeground(palette.text().primary());
        history.applyTheme(theme);
        historyState.applyTheme(theme);
        pagination.applyTheme(theme);
        cards.forEach(card -> card.applyTheme(theme));
        renderHistory(currentHistory);
    }

    /** 출처 하나의 상태·실행 카드(Figma {@code Widget/DataSourceCard} + {@code Widget/SyncProgressCard}). */
    private final class SourceCard {
        private final PublicDataSource source;
        private final CardPanel card;
        private final JLabel sourceName;
        private final JLabel lastSuccess = new JLabel("마지막 성공 · 이력 확인 중");
        private final JLabel progressText = new JLabel();
        private final WrappedLabel notice = new WrappedLabel().followWidth();
        private final JProgressBar progressBar = new JProgressBar();
        private final RsisButton run;
        private final RsisButton cancel;
        private final RsisButton settings;
        private Progress previous;

        SourceCard(PublicDataSource source, AppTheme theme, PublicDataSyncService sync, Runnable openSettings) {
            this.source = source;
            sourceName = new JLabel(source.displayName() + " (" + source.datasetId() + ")");
            card = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
            run = new RsisButton("지금 동기화", RsisButton.Tone.PRIMARY, theme);
            cancel = new RsisButton("동기화 취소", RsisButton.Tone.SECONDARY, theme);
            settings = new RsisButton("API 키 설정", RsisButton.Tone.GHOST, theme);
            run.getAccessibleContext().setAccessibleName(source.displayName() + " 지금 동기화");
            cancel.getAccessibleContext().setAccessibleName(source.displayName() + " 동기화 취소");
            run.addActionListener(e -> sync.start(source, session.current()));
            cancel.addActionListener(e -> sync.cancel(source, session.current()));
            settings.addActionListener(e -> openSettings.run());

            var header = new JPanel(new BorderLayout());
            header.setOpaque(false);
            var identity = column();
            add(identity, sourceName, AppMetrics.SPACE_XS);
            add(identity, lastSuccess, 0);
            header.add(identity, BorderLayout.CENTER);
            var actions = row();
            actions.add(settings);
            actions.add(cancel);
            actions.add(run);
            header.add(actions, BorderLayout.EAST);
            card.add(header, BorderLayout.NORTH);
            progressBar.setPreferredSize(new Dimension(0, AppMetrics.SPACE_SM));
            progressBar.getAccessibleContext().setAccessibleName(source.displayName() + " 동기화 진행률");
            var body = column();
            add(body, progressText, AppMetrics.SPACE_SM);
            add(body, progressBar, AppMetrics.SPACE_SM);
            add(body, notice, 0);
            card.add(body, BorderLayout.CENTER);
        }

        void render(Progress value) {
            boolean admin = AccessGuard.canManageSystem(session.current());
            run.setVisible(admin && !value.running());
            cancel.setVisible(admin && value.running());
            cancel.setEnabled(value.phase() != Phase.APPLYING);
            settings.setVisible(admin && value.issue().filter(issue -> switch (issue) {
                case MISSING_KEY, ENCODED_KEY, EXPIRED_KEY, ACCESS_DENIED, UNREGISTERED_KEY -> true;
                default -> false;
            }).isPresent());
            int percent = value.totalPages() == 0 ? 0 : value.pages() * 100 / value.totalPages();
            String collected = "%d%% · %,d / %,d건 · %d / %d페이지".formatted(percent, value.received(), value.total(),
                    value.pages(), value.totalPages());
            progressText.setText(switch (value.phase()) {
                case IDLE -> admin ? "동기화 대기 중" : "동기화 실행은 시스템 관리자만 할 수 있습니다.";
                case PREPARING -> "동기화 준비 중";
                case FETCHING -> value.totalPages() == 0 ? "첫 페이지를 요청하는 중" : collected + " 수집";
                case APPLYING -> "로컬 DB에 반영하는 중 · " + collected;
                case SUCCESS -> "동기화 완료 · " + counts(value.counts());
                case FAILED -> "동기화 실패";
                case CANCELLED -> "동기화 취소";
            });
            progressBar.setVisible(value.running());
            progressBar.setIndeterminate(value.running() && (value.totalPages() == 0 || value.phase() == Phase.APPLYING));
            progressBar.setValue(percent);
            notice.setText(value.issue().map(issue -> issue.message()).orElse(""));
            notice.setVisible(value.issue().isPresent());
            notice.setForeground(value.phase() == Phase.FAILED ? theme.palette().status().errorText()
                    : theme.palette().text().secondary());
            root.revalidate();
            root.repaint();
        }

        void leave() {
            progressBar.setIndeterminate(false);
            previous = null;
        }

        void applyTheme(AppTheme theme) {
            var palette = theme.palette();
            sourceName.setFont(theme.type().heading().font());
            sourceName.setForeground(palette.text().primary());
            for (JLabel caption : new JLabel[]{progressText, lastSuccess, notice}) {
                caption.setFont(theme.type().caption().font());
                caption.setForeground(palette.text().secondary());
            }
            notice.setLineHeight(theme.type().caption().lineHeight());
            progressBar.setForeground(palette.action().primary());
            progressBar.setBackground(palette.surface().disabled());
            progressBar.setBorderPainted(false);
            card.applyTheme(theme);
            for (RsisButton button : new RsisButton[]{run, cancel, settings}) {
                button.applyTheme(theme);
            }
            render(board.current().of(source));
        }
    }

    private static JPanel row() {
        var result = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_SM, 0));
        result.setOpaque(false);
        return result;
    }

    private static JPanel column() {
        var result = new JPanel();
        result.setOpaque(false);
        result.setLayout(new BoxLayout(result, BoxLayout.Y_AXIS));
        return result;
    }

    private static void add(JPanel column, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(child);
        if (gap > 0) {
            column.add(Box.createVerticalStrut(gap));
        }
    }

    private static final class ScrollColumn extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
            return AppMetrics.SPACE_LG;
        }
        @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return Math.max(AppMetrics.SPACE_LG, r.height - AppMetrics.SPACE_LG);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
