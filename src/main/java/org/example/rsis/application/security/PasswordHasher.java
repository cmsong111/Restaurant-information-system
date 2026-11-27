package org.example.rsis.application.security;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

/**
 * 비밀번호 해시(plan.md 계정 규칙): JDK {@code PBKDF2WithHmacSHA256}, 사용자별 16바이트 salt.
 * 저장 형식 {@code pbkdf2-sha256$<반복 횟수>$<salt base64>$<hash base64>} — 반복 횟수를 함께 저장해 나중에 올릴 수 있다.
 * 비밀번호 평문은 반환·로그·예외에 남기지 않는다.
 */
public final class PasswordHasher {

    public static final String SCHEME = "pbkdf2-sha256";
    /** OWASP 권고(PBKDF2-HMAC-SHA256 600,000회). */
    public static final int DEFAULT_ITERATIONS = 600_000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;

    private final int iterations;
    private final SecureRandom random;

    public PasswordHasher() {
        this(DEFAULT_ITERATIONS, new SecureRandom());
    }

    public PasswordHasher(int iterations, SecureRandom random) {
        this.iterations = iterations;
        this.random = random;
    }

    public String hash(char[] password) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        return hash(password, salt, iterations);
    }

    /** 정해진 salt로 해시한다(샘플 데이터처럼 결과를 재현해야 할 때만). */
    public static String hash(char[] password, byte[] salt, int iterations) {
        byte[] derived = derive(password, salt, iterations);
        Base64.Encoder b64 = Base64.getEncoder().withoutPadding();
        return SCHEME + "$" + iterations + "$" + b64.encodeToString(salt) + "$" + b64.encodeToString(derived);
    }

    /** 저장된 해시와 비교한다. 형식이 맞지 않으면 false. 비교는 상수 시간으로 한다. */
    public static boolean verify(char[] password, String stored) {
        if (stored == null) {
            return false;
        }
        String[] parts = stored.split("\\$");
        if (parts.length != 4 || !SCHEME.equals(parts[0])) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            Base64.Decoder b64 = Base64.getDecoder();
            byte[] salt = b64.decode(parts[2]);
            byte[] expected = b64.decode(parts[3]);
            return MessageDigest.isEqual(expected, derive(password, salt, iterations));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) {
        Objects.requireNonNull(password, "password");
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2를 사용할 수 없습니다", e);
        } finally {
            spec.clearPassword();
        }
    }
}
