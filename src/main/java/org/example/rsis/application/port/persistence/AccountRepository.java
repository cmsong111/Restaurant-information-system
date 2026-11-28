package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.account.UserSession;

import java.time.Instant;
import java.util.Optional;

/** 본인 계정 관리(프로필·비밀번호·탈퇴)용 저장소 포트. {@link TransactionRunner} 안에서 호출한다. */
public interface AccountRepository {

    /** 계정 한 건. {@link #toString()}에 비밀번호 해시를 넣지 않는다. */
    record Account(long id, String email, String displayName, UserSession.Role role, String status, String passwordHash) {
        public boolean active() {
            return "ACTIVE".equals(status);
        }

        @Override
        public String toString() {
            return "Account[id=" + id + ", role=" + role + ", status=" + status + "]";
        }
    }

    /** 탈퇴하면 지워지거나 익명으로 남는 본인 데이터 건수. */
    record Footprint(long bookmarks, long managedStores, long reviews) { }

    Optional<Account> findById(long userId);

    Optional<Account> findByLoginId(String loginId);

    /** @param passwordHash 바꾸지 않으면 null */
    void updateProfile(long userId, String displayName, String passwordHash, Instant now);

    long countActiveSystemAdmins();

    Footprint footprint(long userId);

    /**
     * 탈퇴 처리: 즐겨찾기·매장 소유권·개인 설정을 지우고, 로그인 아이디·비밀번호 해시·표시 이름을 지운 뒤 {@code WITHDRAWN}으로 바꾼다.
     * 리뷰는 지우지 않는다(작성자는 "탈퇴한 사용자"로 표시).
     */
    void withdraw(long userId, Instant now);
}
