package org.example.rsis.ui.navigation;

import org.example.rsis.domain.common.Subscription;

import java.util.Optional;
import java.util.function.Consumer;

/** 화면 이동. 모든 메서드는 EDT에서 호출한다. */
public interface NavigationRouter {

    /** 현재 화면을 뒤로 가기 기록에 남기고 이동한다(목록 → 상세). */
    void navigate(ScreenRoute route);

    /** 뒤로 가기 기록을 비우고 이동한다(사이드바의 최상위 메뉴). */
    void navigateRoot(ScreenRoute route);

    /** 직전 화면으로 돌아간다. 기록이 없으면 false. 탐색 화면은 {@code ExploreStore} 상태를 그대로 복원한다. */
    boolean back();

    Optional<ScreenRoute> currentRoute();

    /** 현재 라우트를 즉시 한 번 전달하고(있다면), 이후 바뀔 때마다 알린다. */
    Subscription onRouteChanged(Consumer<ScreenRoute> listener);
}
