package org.example.rsis.ui.navigation;

import javax.swing.JComponent;

/**
 * {@code CardLayout}에 올라가는 화면. 모든 메서드는 EDT에서 호출된다.
 *
 * <p>화면 객체는 처음 이동할 때 한 번 만들어 재사용한다. 화면 전용 상태·구독은 {@link #onEnter}에서 등록하고
 * {@link #onLeave}에서 해제해, 이동을 반복해도 리스너·구독·조회가 누적되지 않게 한다.
 */
public interface ScreenLifecycle {

    JComponent component();

    /** 화면이 보이기 직전. 구독 등록, 필요하면 조회 시작. */
    void onEnter(ScreenRoute route);

    /** 다른 화면으로 넘어가기 직전. 구독 해제, 화면 전용 {@code RequestGate} 취소. */
    void onLeave();

    /** 앱 종료 시 최종 정리. */
    default void dispose() {
    }
}
