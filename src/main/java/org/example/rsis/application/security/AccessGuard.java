package org.example.rsis.application.security;

import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.account.UserSession.Role;

import java.util.Optional;
import java.util.function.LongFunction;

/** 화면은 세션 역할을 사용하고, 관리자 작업은 트랜잭션 안에서 현재 DB 권한을 다시 확인한다. */
public final class AccessGuard {
    private final LongFunction<Optional<Role>> activeRole;

    public AccessGuard(LongFunction<Optional<Role>> activeRole) {
        this.activeRole = activeRole;
    }

    public static boolean canManageSystem(Optional<UserSession> session) {
        return session.map(UserSession::role).filter(Role.SYSTEM_ADMIN::equals).isPresent();
    }

    public static boolean canManageStores(Optional<UserSession> session) {
        return session.map(UserSession::role).filter(role -> role == Role.STORE_ADMIN || role == Role.SYSTEM_ADMIN)
                .isPresent();
    }

    public void requireSystemAdmin(Optional<UserSession> session) {
        if (!canManageSystem(session)
                || activeRole.apply(session.orElseThrow().userId()).filter(Role.SYSTEM_ADMIN::equals).isEmpty()) {
            throw new SecurityException("시스템 관리자 권한이 필요합니다.");
        }
    }
}
