package org.example.rsis.application.port.system;

import org.example.rsis.domain.settings.ResolvedTheme;

/**
 * OS의 라이트/다크 설정을 판정한다. 프로세스 실행·레지스트리 조회를 할 수 있으므로 EDT에서 호출하지 않는다.
 * 판정할 수 없으면 {@link ResolvedTheme#LIGHT}를 돌려준다.
 */
@FunctionalInterface
public interface OsThemeDetector {
    ResolvedTheme detect();
}
