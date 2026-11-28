package org.example.rsis.ui.navigation;

import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.CardLayout;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 메인 창 하나의 {@code CardLayout}에서 화면을 바꾼다. 화면은 라우트 종류별로 처음 이동할 때 만들어 재사용한다.
 * 이동할 때마다 이전 화면의 {@link ScreenLifecycle#onLeave()} → 다음 화면의 {@link ScreenLifecycle#onEnter}를 호출한다.
 */
public final class CardLayoutRouter implements NavigationRouter {

    private final CardLayout cards = new CardLayout();
    private final JPanel container = new JPanel(cards);
    private final Map<Class<? extends ScreenRoute>, Supplier<? extends ScreenLifecycle>> factories;
    private final Predicate<ScreenRoute> access;
    private final Map<Class<? extends ScreenRoute>, ScreenLifecycle> screens = new HashMap<>();
    private final Deque<ScreenRoute> backStack = new ArrayDeque<>();
    private final List<Consumer<ScreenRoute>> listeners = new ArrayList<>();
    private ScreenRoute current;
    private ScreenLifecycle currentScreen;

    private CardLayoutRouter(Map<Class<? extends ScreenRoute>, Supplier<? extends ScreenLifecycle>> factories,
                             Predicate<ScreenRoute> access) {
        this.factories = Map.copyOf(factories);
        this.access = access;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** 사이드바 오른쪽에 놓을 화면 영역. */
    public JComponent container() {
        return container;
    }

    void applyTheme(AppTheme theme) {
        requireEdt();
        for (var screen : screens.values()) {
            if (screen instanceof ThemeAware aware) {
                aware.applyTheme(theme);
            }
        }
    }

    @Override
    public void navigate(ScreenRoute route) {
        requireEdt();
        if (!access.test(route) || route.equals(current)) {
            return;
        }
        if (current != null) {
            backStack.push(current);
        }
        show(route);
    }

    @Override
    public void navigateRoot(ScreenRoute route) {
        requireEdt();
        if (!access.test(route)) {
            return;
        }
        backStack.clear();
        if (!route.equals(current)) {
            show(route);
        }
    }

    @Override
    public boolean back() {
        requireEdt();
        while (!backStack.isEmpty()) {
            var route = backStack.pop();
            if (access.test(route)) {
                show(route);
                return true;
            }
        }
        return false;
    }

    public void recheckAccess(ScreenRoute fallback) {
        requireEdt();
        backStack.removeIf(route -> !access.test(route));
        if (current != null && !access.test(current)) {
            navigateRoot(fallback);
        }
    }

    @Override
    public Optional<ScreenRoute> currentRoute() {
        requireEdt();
        return Optional.ofNullable(current);
    }

    @Override
    public Subscription onRouteChanged(Consumer<ScreenRoute> listener) {
        requireEdt();
        listeners.add(listener);
        if (current != null) {
            listener.accept(current);
        }
        return () -> listeners.remove(listener);
    }

    /** 앱 종료 시 만든 화면을 모두 정리한다. */
    public void dispose() {
        requireEdt();
        if (currentScreen != null) {
            currentScreen.onLeave();
            currentScreen = null;
        }
        screens.values().forEach(ScreenLifecycle::dispose);
        listeners.clear();
    }

    private void show(ScreenRoute route) {
        ScreenLifecycle next = screens.computeIfAbsent(route.getClass(), this::create);
        if (currentScreen != null) {
            currentScreen.onLeave();
        }
        next.onEnter(route);
        cards.show(container, cardKey(route.getClass()));
        current = route;
        currentScreen = next;
        List.copyOf(listeners).forEach(l -> l.accept(route));
    }

    private ScreenLifecycle create(Class<? extends ScreenRoute> type) {
        Supplier<? extends ScreenLifecycle> factory = factories.get(type);
        if (factory == null) {
            throw new IllegalArgumentException("등록되지 않은 화면입니다: " + type.getSimpleName());
        }
        ScreenLifecycle screen = factory.get();
        container.add(screen.component(), cardKey(type));
        return screen;
    }

    private static String cardKey(Class<? extends ScreenRoute> type) {
        return type.getSimpleName();
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("화면 이동은 Swing EDT에서만 할 수 있습니다");
        }
    }

    public static final class Builder {
        private final Map<Class<? extends ScreenRoute>, Supplier<? extends ScreenLifecycle>> factories = new LinkedHashMap<>();
        private Predicate<ScreenRoute> access = route -> true;

        public <R extends ScreenRoute> Builder screen(Class<R> routeType, Supplier<? extends ScreenLifecycle> factory) {
            factories.put(routeType, factory);
            return this;
        }

        public Builder access(Predicate<ScreenRoute> access) {
            this.access = access;
            return this;
        }

        public CardLayoutRouter build() {
            return new CardLayoutRouter(factories, access);
        }
    }
}
