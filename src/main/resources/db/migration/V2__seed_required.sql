-- RSIS 필수 시드 V2: 앱 동작에 필요한 최소 데이터
-- SYS_PROPS 시스템 전역 기본값 + 기본 관리자 계정(admin / admin, SYSTEM_ADMIN, PBKDF2 해시로만 저장).
-- 이후 기본값 마이그레이션은 사용자가 바꾼 값을 덮어쓰지 않도록 새 키만 INSERT한다.
-- 초기화 완료 표시·스키마 버전은 Flyway(flyway_schema_history)가 관리하므로 두지 않는다.

-- SYS_PROPS
INSERT INTO SYS_PROPS (prop_key, scope_type, owner_user_id, required_role, category, prop_value, value_type, is_secret, description, updated_by, updated_at)
VALUES
    ('system.appearance.default_theme', 'SYSTEM', NULL, 'SYSTEM_ADMIN', 'APPEARANCE', 'SYSTEM', 'STRING', FALSE,
     '비로그인 상태의 테마 모드: LIGHT | DARK | SYSTEM', NULL, CURRENT_TIMESTAMP),
    ('system.kakao.loopback_port', 'SYSTEM', NULL, 'SYSTEM_ADMIN', 'MAP', '18765', 'INT', FALSE,
     '카카오 지도 루프백 HTTP 포트 (카카오 콘솔 등록 도메인과 함께 변경)', NULL, CURRENT_TIMESTAMP),
    ('system.cache.image.max_mb', 'SYSTEM', NULL, 'SYSTEM_ADMIN', 'CACHE', '200', 'INT', FALSE,
     '이미지 디스크 캐시 최대 크기(MB)', NULL, CURRENT_TIMESTAMP);

-- APP_USER
INSERT INTO APP_USER (id, email, password_hash, display_name, role, external_user_id, status, created_at, updated_at) VALUES (1, 'admin', 'pbkdf2-sha256$600000$s/NMHGxEOE5mNv5gy/3/Tw$Hfpzf8a9oUfM5nB9Ke8UbAYzD/JJavV94TTxzecl7Ew', '관리자', 'SYSTEM_ADMIN', NULL, 'ACTIVE', TIMESTAMP WITH TIME ZONE '2026-11-27 12:00:00Z', TIMESTAMP WITH TIME ZONE '2026-11-27 12:00:00Z');

-- 이후 앱에서 추가하는 행이 시드 ID와 겹치지 않게 ID 시작값을 옮긴다
ALTER TABLE APP_USER ALTER COLUMN id RESTART WITH 2;
