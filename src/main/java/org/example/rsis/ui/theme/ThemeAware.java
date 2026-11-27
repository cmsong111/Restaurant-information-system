package org.example.rsis.ui.theme;

/**
 * {@code UIManager} 기본값만으로 다시 칠해지지 않는 커스텀 컴포넌트가 구현한다.
 * 테마가 바뀌면 EDT에서 호출된다.
 */
@FunctionalInterface
public interface ThemeAware {
    void applyTheme(AppTheme theme);
}
