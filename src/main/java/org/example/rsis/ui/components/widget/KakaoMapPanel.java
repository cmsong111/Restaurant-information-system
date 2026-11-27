package org.example.rsis.ui.components.widget;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebView;
import javafx.util.Duration;
import org.example.rsis.application.port.map.MapContentServer;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.store.KakaoMapLinks;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** 탐색과 상세에서 재사용하는 Swing 지도와 폴백. 화면 또는 탭을 벗어나면 현재 WebView를 정리한다. */
public final class KakaoMapPanel extends JPanel implements ThemeAware {
    public record Location(String name, String address, Optional<GeoPoint> coordinates) { }

    private enum Status {
        LOADING(Tag.Tone.INFO, "지도 불러오는 중", "카카오 지도와 매장 위치를 불러오고 있습니다."),
        READY(Tag.Tone.SUCCESS, "매장 위치", ""),
        NO_COORDINATES(Tag.Tone.NEUTRAL, "좌표 누락", "등록된 위도·경도가 없습니다. 주소를 복사해 지도에서 찾아 주세요."),
        NO_KEY(Tag.Tone.WARNING, "카카오 지도 키 미설정", "KAKAO_JS_KEY 또는 로컬 설정에 JavaScript 키를 등록해 주세요."),
        OFFLINE(Tag.Tone.WARNING, "지도 연결 실패", "네트워크 연결을 확인한 뒤 정보 탭을 다시 열어 주세요."),
        KEY_REJECTED(Tag.Tone.WARNING, "카카오 지도 인증 실패", "JavaScript 키와 카카오에 등록한 로컬 주소를 확인해 주세요."),
        QUOTA(Tag.Tone.WARNING, "카카오 지도 요청 한도 초과", "카카오 지도 사용량을 확인하거나 브라우저에서 위치를 확인해 주세요."),
        PORT_IN_USE(Tag.Tone.WARNING, "지도 포트 사용 중", "포트를 사용 중인 프로그램을 닫거나 지도 포트 설정과 카카오 등록 주소를 함께 변경해 주세요."),
        UNAVAILABLE(Tag.Tone.ERROR, "앱 내 지도를 열 수 없음", "주소를 복사하거나 브라우저에서 카카오 지도를 열 수 있습니다.");

        private final Tag.Tone tone;
        private final String title;
        private final String description;

        Status(Tag.Tone tone, String title, String description) {
            this.tone = tone;
            this.title = title;
            this.description = description;
        }
    }

    private final MapContentServer server;
    private final int port;
    private final ExecutorService io;
    private final Consumer<URI> openBrowser;
    private final Consumer<String> copyAddress;
    private final RequestGate requests = RequestGate.forNetwork();
    private final JPanel content = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
    private final JPanel statusSlot = new JPanel(new BorderLayout());

    // Swing EDT에서만 접근한다.
    private AppTheme theme;
    private Location location;
    private Status status;
    private boolean preview;
    private JFXPanel bridge;
    // JavaFX Application Thread에서만 접근한다.
    private Timeline monitor;
    private WebView page;

    public KakaoMapPanel(AppTheme theme, MapContentServer server, int port, ExecutorService io,
                         Consumer<URI> openBrowser, Consumer<String> copyAddress) {
        super(new BorderLayout());
        this.theme = theme;
        this.server = server;
        this.port = port;
        this.io = io;
        this.openBrowser = openBrowser;
        this.copyAddress = copyAddress;
        setOpaque(false);
        content.setOpaque(false);
        statusSlot.setOpaque(false);
        content.add(statusSlot, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
    }

    public void showLocation(Location next) {
        showLocation(next, false);
    }

    public void showPreview(Location next) {
        showLocation(next, true);
    }

    private void showLocation(Location next, boolean preview) {
        if (next.equals(location) && this.preview == preview) {
            return;
        }
        clear();
        location = next;
        this.preview = preview;
        if (next.coordinates().isEmpty()) {
            showStatus(Status.NO_COORDINATES);
            return;
        }
        showStatus(Status.LOADING);
        long request = requests.nextToken();
        GeoPoint point = next.coordinates().orElseThrow();
        try {
            requests.track(io.submit(() -> {
                try {
                    MapContentServer.Startup result = server.start(port);
                    URI uri = result == MapContentServer.Startup.RUNNING ? server.pageUri(point) : null;
                    SwingUtilities.invokeLater(() -> {
                        if (requests.isLatest(request)) {
                            showStartupResult(request, result, uri);
                        }
                    });
                } catch (RuntimeException e) {
                    SwingUtilities.invokeLater(() -> finish(request, Status.UNAVAILABLE));
                }
            }));
        } catch (RejectedExecutionException e) {
            finish(request, Status.UNAVAILABLE);
        }
    }

    private void showStartupResult(long request, MapContentServer.Startup result, URI uri) {
        switch (result) {
            case NO_KEY -> finish(request, Status.NO_KEY);
            case PORT_IN_USE -> finish(request, Status.PORT_IN_USE);
            case FAILED -> finish(request, Status.UNAVAILABLE);
            case RUNNING -> openWebView(request, uri);
        }
    }

    private void openWebView(long request, URI uri) {
        try {
            if (bridge == null) {
                Platform.setImplicitExit(false);
                bridge = new JFXPanel();
            }
            JFXPanel target = bridge;
            target.setPreferredSize(new Dimension(0, preview ? AppMetrics.MAP_PREVIEW_HEIGHT : AppMetrics.MAP_VIEW_HEIGHT));
            content.remove(statusSlot);
            content.add(statusSlot, BorderLayout.SOUTH);
            content.add(target, BorderLayout.CENTER);
            content.revalidate();
            Platform.runLater(() -> loadPage(request, uri, target));
        } catch (RuntimeException | LinkageError e) {
            finish(request, Status.UNAVAILABLE);
        }
    }

    private void loadPage(long request, URI uri, JFXPanel target) {
        if (!requests.isLatest(request)) {
            return;
        }
        try {
            clearPage(target);
            page = new WebView();
            var engine = page.getEngine();
            engine.setCreatePopupHandler(features -> null);
            String pageUrl = uri.toASCIIString().split("#", 2)[0];
            engine.locationProperty().addListener((obs, oldLocation, newLocation) -> {
                if (!newLocation.isEmpty() && !pageUrl.equals(newLocation) && !newLocation.startsWith(pageUrl + "#")) {
                    engine.getLoadWorker().cancel();
                }
            });
            target.setScene(new Scene(page));
            engine.load(uri.toASCIIString());
            monitor = new Timeline(new KeyFrame(Duration.millis(200), event -> {
                try {
                    if (engine.getLoadWorker().getState() == Worker.State.FAILED) {
                        report(request, Status.OFFLINE);
                    } else if (engine.getLoadWorker().getState() == Worker.State.SUCCEEDED) {
                        Object state = engine.executeScript("document.body && document.body.dataset.status");
                        if ("ready".equals(state)) {
                            report(request, Status.READY);
                        } else if ("sdk-error".equals(state)) {
                            reportSdkFailure(request);
                        }
                    }
                } catch (RuntimeException e) {
                    report(request, Status.UNAVAILABLE);
                }
            }));
            monitor.setCycleCount(60);
            monitor.setOnFinished(event -> {
                try {
                    Object state = engine.executeScript("document.body && document.body.dataset.status");
                    if ("loading".equals(state) || "sdk-error".equals(state)) {
                        reportSdkFailure(request);
                    } else {
                        report(request, Status.OFFLINE);
                    }
                } catch (RuntimeException e) {
                    report(request, Status.OFFLINE);
                }
            });
            monitor.play();
        } catch (RuntimeException | LinkageError e) {
            report(request, Status.UNAVAILABLE);
        }
    }

    private void report(long request, Status result) {
        stopMonitor();
        SwingUtilities.invokeLater(() -> finish(request, result));
    }

    private void reportSdkFailure(long request) {
        stopMonitor();
        SwingUtilities.invokeLater(() -> {
            if (!requests.isLatest(request)) {
                return;
            }
            try {
                requests.track(io.submit(() -> {
                    Status result = switch (server.checkSdkFailure()) {
                        case QUOTA_EXCEEDED -> Status.QUOTA;
                        case KEY_REJECTED -> Status.KEY_REJECTED;
                        case UNAVAILABLE -> Status.OFFLINE;
                    };
                    SwingUtilities.invokeLater(() -> finish(request, result));
                }));
            } catch (RejectedExecutionException e) {
                finish(request, Status.OFFLINE);
            }
        });
    }

    private void finish(long request, Status result) {
        if (!requests.isLatest(request)) {
            return;
        }
        if (result != Status.READY) {
            detachWebView();
        }
        showStatus(result);
    }

    private void showStatus(Status next) {
        status = next;
        statusSlot.setVisible(!preview || next != Status.READY);
        Location displayed = location;
        String address = displayed.address().isBlank() ? "주소 없음" : displayed.address();
        String description = next == Status.PORT_IN_USE
                ? "포트 " + port + "을(를) 사용 중입니다. " + next.description : next.description;
        var copy = new MapFallbackPanel.Action("주소 복사", RsisButton.Tone.SECONDARY,
                !displayed.address().isBlank(), () -> copyAddress.accept(displayed.address()));
        List<MapFallbackPanel.Action> actions = preview ? List.of(copy) : displayed.coordinates().map(point -> List.of(copy,
                new MapFallbackPanel.Action("브라우저에서 카카오맵 열기 ↗", RsisButton.Tone.PRIMARY, true,
                        () -> openBrowser.accept(KakaoMapLinks.place(displayed.name(), point))))).orElseGet(() -> List.of(copy));
        JComponent view = new MapFallbackPanel(next.tone, next.title, address, description, actions, theme);
        statusSlot.removeAll();
        statusSlot.add(view, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    /** 탭이나 상세 화면 이탈 시 호출한다. */
    public void clear() {
        if (location == null) {
            return;
        }
        requests.cancelCurrent();
        location = null;
        status = null;
        detachWebView();
        statusSlot.removeAll();
    }

    private void detachWebView() {
        JFXPanel target = bridge;
        if (target != null && target.getParent() == content) {
            content.remove(target);
            content.remove(statusSlot);
            content.add(statusSlot, BorderLayout.NORTH);
            Platform.runLater(() -> clearPage(target));
        }
    }

    private void clearPage(JFXPanel target) {
        stopMonitor();
        if (page != null) {
            page.getEngine().getLoadWorker().cancel();
            page.getEngine().load(null);
            page = null;
        }
        target.setScene(null);
    }

    private void stopMonitor() {
        if (monitor != null) {
            monitor.stop();
            monitor = null;
        }
    }

    /** 화면 해제 후 앱 종료 스레드에서만 호출한다. 앞서 요청한 WebView 정리까지 기다린다. */
    public void awaitWebViewCleanup() throws InterruptedException {
        if (bridge != null) {
            CountDownLatch drained = new CountDownLatch(1);
            Platform.runLater(drained::countDown);
            if (!drained.await(3, TimeUnit.SECONDS)) {
                throw new IllegalStateException("JavaFX 지도 정리 시간이 초과되었습니다");
            }
        }
    }

    public void exitJavaFx() {
        if (bridge != null) {
            Platform.exit();
        }
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        if (status != null) {
            showStatus(status);
        }
    }
}
