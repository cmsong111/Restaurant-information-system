-- SYS_PROPS 시스템 전역 기본값.
-- 이후 기본값 마이그레이션은 사용자가 바꾼 값을 덮어쓰지 않도록 새 키만 INSERT한다.
-- 초기화 완료 표시·스키마 버전은 Flyway(flyway_schema_history)가 관리하므로 두지 않는다.
INSERT INTO SYS_PROPS (prop_key, scope_type, owner_user_id, required_role, category, prop_value, value_type, is_secret, description, updated_by, updated_at)
VALUES
    ('system.appearance.default_theme', 'SYSTEM', NULL, 'SYSTEM_ADMIN', 'APPEARANCE', 'SYSTEM', 'STRING', FALSE,
     '비로그인 상태의 테마 모드: LIGHT | DARK | SYSTEM', NULL, CURRENT_TIMESTAMP),
    ('system.kakao.loopback_port', 'SYSTEM', NULL, 'SYSTEM_ADMIN', 'MAP', '18765', 'INT', FALSE,
     '카카오 지도 루프백 HTTP 포트 (카카오 콘솔 등록 도메인과 함께 변경)', NULL, CURRENT_TIMESTAMP),
    ('system.cache.image.max_mb', 'SYSTEM', NULL, 'SYSTEM_ADMIN', 'CACHE', '200', 'INT', FALSE,
     '이미지 디스크 캐시 최대 크기(MB)', NULL, CURRENT_TIMESTAMP);
