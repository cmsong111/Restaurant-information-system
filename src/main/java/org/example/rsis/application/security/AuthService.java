package org.example.rsis.application.security;

import org.example.rsis.application.port.persistence.LoginAccountRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;

import java.util.Locale;
import java.util.Optional;

public final class AuthService {
    private final TransactionRunner transactions;
    private final LoginAccountRepository accounts;

    public AuthService(TransactionRunner transactions, LoginAccountRepository accounts) {
        this.transactions = transactions;
        this.accounts = accounts;
    }

    /** 조회 트랜잭션을 닫은 뒤 비밀번호를 검증한다. 전달한 배열의 정리는 호출자가 맡는다. */
    public Optional<UserSession> login(String loginId, char[] password) {
        String id = loginId.strip();
        if (id.isEmpty() || id.length() > 180 || password.length == 0) {
            return Optional.empty();
        }
        String email = id.indexOf('@') >= 0 ? id.toLowerCase(Locale.ROOT) : id;
        var credentials = transactions.readOnly(() -> {
            var exact = accounts.findActiveByLoginId(id);
            return exact.isPresent() || id.equals(email) ? exact : accounts.findActiveByLoginId(email);
        });
        return credentials.filter(account -> PasswordHasher.verify(password, account.passwordHash()))
                .map(LoginAccountRepository.Credentials::user);
    }
}
