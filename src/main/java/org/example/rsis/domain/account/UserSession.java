package org.example.rsis.domain.account;

/** 앱 실행 중 로그인한 사용자. 인증 정보는 담지 않는다. */
public record UserSession(long userId, String displayName, Role role) {
    public enum Role {
        USER("일반 회원"),
        STORE_ADMIN("매장 관리자"),
        SYSTEM_ADMIN("시스템 관리자");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
