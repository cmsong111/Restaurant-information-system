package org.example.rsis.ui.navigation;

import org.example.rsis.domain.account.UserSession;
import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardLayoutRouterTest {

    @Test
    void roleChangesProtectRoutesAndRemoveRestrictedHistory() throws Exception {
        onEdt(() -> {
            var authority = new java.util.concurrent.atomic.AtomicReference<Optional<UserSession>>(Optional.empty());
            List<String> log = new ArrayList<>();
            var home = new ScreenRoute.Explore();
            var shops = new ScreenRoute.AdminStores(null);
            var history = new ScreenRoute.DataSync(false);
            var merge = new ScreenRoute.DataSync(true);
            var router = CardLayoutRouter.builder()
                    .access(route -> NavSection.allows(route, authority.get()))
                    .screen(ScreenRoute.Explore.class, () -> new RecordingScreen("home", log))
                    .screen(ScreenRoute.AdminStores.class, () -> new RecordingScreen("shops", log))
                    .screen(ScreenRoute.DataSync.class, () -> new RecordingScreen("sync", log)).build();
            router.navigateRoot(home);
            router.navigate(shops);
            router.navigateRoot(merge);
            assertEquals(home, router.currentRoute().orElseThrow());
            router.navigate(history);
            assertEquals(history, router.currentRoute().orElseThrow());

            authority.set(Optional.of(new UserSession(1, "매장 계정", UserSession.Role.STORE_ADMIN)));
            router.navigate(shops);
            router.navigate(merge);
            assertEquals(shops, router.currentRoute().orElseThrow());
            router.navigate(history);
            authority.set(Optional.empty());
            router.recheckAccess(home);
            assertTrue(router.back());
            assertEquals(history, router.currentRoute().orElseThrow());
            assertTrue(router.back());
            assertEquals(home, router.currentRoute().orElseThrow());

            authority.set(Optional.of(new UserSession(2, "시스템 계정", UserSession.Role.SYSTEM_ADMIN)));
            router.navigate(merge);
            assertEquals(merge, router.currentRoute().orElseThrow());
            authority.set(Optional.of(new UserSession(3, "일반 계정", UserSession.Role.USER)));
            router.recheckAccess(home);
            assertEquals(home, router.currentRoute().orElseThrow());
            assertFalse(router.back());
        });
    }

    /** 화면 수명 호출을 기록하는 테스트용 화면. */
    static final class RecordingScreen implements ScreenLifecycle {
        final String name;
        final List<String> log;
        final JPanel panel = new JPanel();

        RecordingScreen(String name, List<String> log) {
            this.name = name;
            this.log = log;
        }

        @Override public JComponent component() { return panel; }
        @Override public void onEnter(ScreenRoute route) { log.add("enter " + name); }
        @Override public void onLeave() { log.add("leave " + name); }
        @Override public void dispose() { log.add("dispose " + name); }
    }

    @Test
    void navigateCallsLeaveThenEnterAndBackRestoresPreviousRoute() throws Exception {
        onEdt(() -> {
            List<String> log = new ArrayList<>();
            AtomicInteger detailCreated = new AtomicInteger();
            CardLayoutRouter router = CardLayoutRouter.builder()
                    .screen(ScreenRoute.Explore.class, () -> new RecordingScreen("explore", log))
                    .screen(ScreenRoute.StoreDetail.class, () -> {
                        detailCreated.incrementAndGet();
                        return new RecordingScreen("detail", log);
                    })
                    .build();
            List<ScreenRoute> seen = new ArrayList<>();
            router.onRouteChanged(seen::add);

            var explore = new ScreenRoute.Explore();
            var detail = new ScreenRoute.StoreDetail(7, false);
            var favorite = new ScreenRoute.StoreDetail(8, ScreenRoute.StoreDetail.Origin.BOOKMARKS);
            router.navigateRoot(explore);
            router.navigate(detail);
            router.navigate(new ScreenRoute.StoreDetail(7, false)); // 같은 라우트는 무시
            router.navigate(favorite);
            assertTrue(router.back());
            assertTrue(router.back());
            assertFalse(router.back());

            assertEquals(List.of(
                    "enter explore",
                    "leave explore",
                    "enter detail",
                    "leave detail",
                    "enter detail",
                    "leave detail",
                    "enter detail",
                    "leave detail",
                    "enter explore"), log);
            assertEquals(1, detailCreated.get(), "화면은 한 번만 만들고 재사용한다");
            assertEquals(explore, router.currentRoute().orElseThrow());
            assertEquals(List.of(explore, detail, favorite, detail, explore), seen);
        });
    }

    @Test
    void navigateRootClearsBackStack() throws Exception {
        onEdt(() -> {
            List<String> log = new ArrayList<>();
            CardLayoutRouter router = CardLayoutRouter.builder()
                    .screen(ScreenRoute.Explore.class, () -> new RecordingScreen("explore", log))
                    .screen(ScreenRoute.StoreDetail.class, () -> new RecordingScreen("detail", log))
                    .screen(ScreenRoute.Settings.class, () -> new RecordingScreen("settings", log))
                    .build();

            router.navigateRoot(new ScreenRoute.Explore());
            router.navigate(new ScreenRoute.StoreDetail(1, false));
            router.navigateRoot(new ScreenRoute.Settings());

            assertFalse(router.back());
            router.dispose();
            assertTrue(log.containsAll(List.of("leave settings", "dispose explore", "dispose detail", "dispose settings")));
        });
    }

    @Test
    void unknownRouteAndOffEdtUseAreRejected() throws Exception {
        CardLayoutRouter[] holder = new CardLayoutRouter[1];
        onEdt(() -> {
            holder[0] = CardLayoutRouter.builder().build();
            assertThrows(IllegalArgumentException.class, () -> holder[0].navigate(new ScreenRoute.Login()));
        });
        assertThrows(IllegalStateException.class, () -> holder[0].navigate(new ScreenRoute.Login()));
    }

    @Test
    void childRoutesHighlightTheirParentSection() {
        assertEquals(NavSection.EXPLORE, NavSection.of(new ScreenRoute.StoreDetail(1, false)).orElseThrow());
        assertEquals(NavSection.RECOMMEND, NavSection.of(new ScreenRoute.StoreDetail(1, true)).orElseThrow());
        assertEquals(NavSection.RECOMMEND,
                NavSection.of(new ScreenRoute.StoreDetail(1, ScreenRoute.StoreDetail.Origin.BOOKMARKS)).orElseThrow());
        assertEquals(NavSection.ADMIN_STORES, NavSection.of(new ScreenRoute.AdminStoreDetail(3)).orElseThrow());
        assertEquals(NavSection.SETTINGS, NavSection.of(new ScreenRoute.Licenses()).orElseThrow());
        assertTrue(NavSection.of(new ScreenRoute.Login()).isEmpty());
    }

    static void onEdt(Runnable body) throws Exception {
        Throwable[] error = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                body.run();
            } catch (Throwable t) {
                error[0] = t;
            }
        });
        if (error[0] instanceof Error e) throw e;
        if (error[0] instanceof Exception e) throw e;
    }
}
