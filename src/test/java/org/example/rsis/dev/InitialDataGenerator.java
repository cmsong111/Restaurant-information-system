package org.example.rsis.dev;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.PasswordHasher;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.StoreImages;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 개발용: 초기 데이터 Flyway 마이그레이션 {@code V3__seed_stores.sql}, {@code V4__seed_menus.sql},
 * {@code V5__seed_reviews.sql}을 만든다. admin 계정은 손으로 관리하는 {@code V2__seed_required.sql}에 있다.
 *
 * <ul>
 *   <li>V3 가게: 부산맛집정보 2026-11-27 실측 응답 539건 전체를 실제 파서·{@link CatalogImportService}로 반영 —
 *       STORE_SOURCE_RECORD·해시·대체 이미지까지 운영과 같아, 이후 실제 동기화가 이어서 갱신한다.</li>
 *   <li>V5 계정: user1~user50(USER). 비밀번호는 아이디와 같고 PBKDF2 해시로만 저장한다.</li>
 *   <li>메뉴: 실측 대표 메뉴(가격 포함)를 우선 쓰고 업종별 메뉴로 3~5개를 채운다.</li>
 *   <li>리뷰: 고정 시드 난수로 가게당 0~6개, 평점은 4~5점 위주, 일부는 삭제(소프트) 상태.</li>
 * </ul>
 * 같은 입력이면 같은 파일이 나온다(고정 시각·시드·salt).
 *
 * <pre>.\gradlew.bat generateInitialData</pre>
 */
public final class InitialDataGenerator {

    static final int USER_COUNT = 50;
    static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");
    static final long SEED = 20261127L;

    private InitialDataGenerator() {
    }

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args.length > 0 ? args[0] : "src/main/resources/db/migration");
        Path tmp = Files.createTempDirectory("rsis-initial-data");
        AppPaths paths = new AppPaths(tmp.resolve("db"), tmp.resolve("home"));
        // 자기가 만들 V3~V5가 적용되지 않은 스키마(V2: SYS_PROPS·admin까지)에서 시작한다.
        EntityManagerFactory emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).migrateOnlyUpTo("2").open();
        try {
            var tx = new JpaTransactionRunner(emf);
            List<ImportedStoreRecord> picked = BusanFoodFixtures.loadAll();
            new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.fixed(NOW, ZoneOffset.UTC))
                    .apply(PublicDataSource.BUSAN_FOOD, picked);
        } finally {
            emf.close();
        }
        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", "")) {
            Random random = new Random(SEED);
            insertUsers(c);
            Map<Long, List<String>> menus = insertMenus(c, random);
            insertReviews(c, random, menus);
            Files.createDirectories(outDir);
            for (SeedFile file : SEED_FILES) {
                Path out = outDir.resolve(file.name());
                Files.writeString(out, dump(c, file), StandardCharsets.UTF_8);
                System.out.println("wrote " + out.toAbsolutePath());
            }
        }
    }

    // ---- 계정 ----

    private static final String[] NICK_A = {"배고픈", "느긋한", "부지런한", "단골", "새벽", "바다", "골목", "든든한", "까다로운", "산책하는"};
    private static final String[] NICK_B = {"갈매기", "미식가", "탐험가", "여행자", "국밥러", "빵순이", "면치기", "식객", "동백", "고양이"};

    private static void insertUsers(Connection c) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO APP_USER (id, email, password_hash, display_name, role, external_user_id, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, NULL, 'ACTIVE', ?, ?)""")) {
            // admin(id 1)은 V2__seed_required.sql에 있다.
            for (int i = 1; i <= USER_COUNT; i++) {
                String nick = NICK_A[(i - 1) % NICK_A.length] + " " + NICK_B[((i - 1) / NICK_A.length + i) % NICK_B.length] + " " + i;
                addUser(ps, i + 1, "user" + i, nick, "USER");
            }
            ps.executeBatch();
        }
    }

    private static void addUser(PreparedStatement ps, long id, String login, String name, String role) throws Exception {
        byte[] salt = Arrays.copyOf(MessageDigest.getInstance("SHA-256")
                .digest(("rsis-initial-salt:" + login).getBytes(StandardCharsets.UTF_8)), 16);
        ps.setLong(1, id);
        ps.setString(2, login);
        ps.setString(3, PasswordHasher.hash(login.toCharArray(), salt, PasswordHasher.DEFAULT_ITERATIONS));
        ps.setString(4, name);
        ps.setString(5, role);
        ps.setObject(6, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        ps.setObject(7, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        ps.addBatch();
    }

    // ---- 메뉴 ----

    private static final Pattern PRICE = Pattern.compile("[￦₩]\\s*([\\d,]+)");
    private static final Map<FoodType, String[][]> TEMPLATES = new EnumMap<>(FoodType.class);

    static {
        TEMPLATES.put(FoodType.KOREAN, new String[][]{{"된장찌개", "9000"}, {"김치찌개", "9000"}, {"제육볶음", "11000"}, {"공깃밥", "1000"}, {"계절 나물 비빔밥", "10000"}});
        TEMPLATES.put(FoodType.CHINESE, new String[][]{{"짜장면", "7000"}, {"짬뽕", "9000"}, {"탕수육(소)", "18000"}, {"볶음밥", "9000"}, {"군만두", "7000"}});
        TEMPLATES.put(FoodType.JAPANESE, new String[][]{{"모둠 초밥", "18000"}, {"연어 덮밥", "15000"}, {"새우튀김 우동", "10000"}, {"돈카츠 정식", "13000"}, {"미소된장국", "3000"}});
        TEMPLATES.put(FoodType.WESTERN, new String[][]{{"토마토 파스타", "16000"}, {"크림 리조또", "17000"}, {"마르게리타 피자", "19000"}, {"시저 샐러드", "12000"}, {"채끝 스테이크", "32000"}});
        TEMPLATES.put(FoodType.FASTFOOD, new String[][]{{"클래식 버거", "8500"}, {"치즈 버거", "9500"}, {"감자튀김", "4000"}, {"후라이드 치킨", "19000"}, {"콜라", "2500"}});
        TEMPLATES.put(FoodType.SNACK, new String[][]{{"떡볶이", "5000"}, {"김밥", "4000"}, {"모둠 튀김", "6000"}, {"순대", "5000"}, {"어묵", "3000"}});
        TEMPLATES.put(FoodType.DESSERT, new String[][]{{"크루아상", "4500"}, {"소금빵", "3500"}, {"치즈 케이크", "7000"}, {"팥빙수", "11000"}, {"아메리카노", "4500"}});
        TEMPLATES.put(FoodType.DRINK, new String[][]{{"아메리카노", "4500"}, {"카페라테", "5500"}, {"수제 레몬에이드", "6000"}, {"생맥주", "6000"}, {"모둠 안주", "18000"}});
        TEMPLATES.put(FoodType.ETC, new String[][]{{"오늘의 정식", "12000"}, {"셰프 추천 코스", "45000"}, {"계절 샐러드", "11000"}, {"수프", "6000"}, {"디저트", "7000"}});
    }

    private static Map<Long, List<String>> insertMenus(Connection c, Random random) throws Exception {
        Map<Long, List<String>> menuNames = new java.util.LinkedHashMap<>();
        long menuId = 1;
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT id, category_code, representative_menu FROM STORE ORDER BY id");
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO MENU_ITEM (id, store_id, name, price_krw, description, image_url, is_signature, display_order, created_at, updated_at)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            while (rs.next()) {
                long storeId = rs.getLong(1);
                FoodType type = FoodType.fromCode(rs.getString(2));
                List<String[]> items = parseRepresentative(rs.getString(3));
                int target = 3 + random.nextInt(3);
                for (String[] t : TEMPLATES.get(type)) {
                    if (items.size() >= target) {
                        break;
                    }
                    if (items.stream().noneMatch(i -> i[0].equals(t[0]))) {
                        items.add(new String[]{t[0], t[1]});
                    }
                }
                List<String> names = new ArrayList<>();
                for (int order = 0; order < items.size(); order++) {
                    String[] item = items.get(order);
                    ps.setLong(1, menuId);
                    ps.setLong(2, storeId);
                    ps.setString(3, StoreText.truncate(item[0], 120));
                    ps.setLong(4, Long.parseLong(item[1]));
                    ps.setString(5, order == 0 ? "가게 대표 메뉴" : null);
                    ps.setString(6, StoreImages.menuPlaceholderFor(menuId));
                    ps.setBoolean(7, order == 0);
                    ps.setInt(8, order);
                    ps.setObject(9, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
                    ps.setObject(10, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
                    ps.addBatch();
                    names.add(item[0]);
                    menuId++;
                }
                menuNames.put(storeId, names);
            }
            ps.executeBatch();
        }
        return menuNames;
    }

    /** "돼지국밥 ￦9,000\n수육 ￦24,000" 또는 "복국, 복매운탕" → [이름, 가격]. 가격이 없으면 업종 평균 근처로 둔다. */
    static List<String[]> parseRepresentative(String text) {
        List<String[]> items = new ArrayList<>();
        if (text == null) {
            return items;
        }
        Set<String> seen = new LinkedHashSet<>();
        // 천 단위 쉼표(￦9,000)는 나누지 않는다: 쉼표 뒤에 숫자 세 자리가 오면 구분자가 아니다.
        for (String part : text.split("[\\n/]|,(?!\\d{3})")) {
            String raw = part.strip();
            if (raw.isEmpty()) {
                continue;
            }
            Matcher m = PRICE.matcher(raw);
            String price = m.find() ? m.group(1).replace(",", "") : null;
            String name = raw.replaceAll("[￦₩]\\s*[\\d,]+(\\s*-\\s*[\\d,]*)?", "").replaceAll("\\s+", " ").strip();
            if (name.isEmpty() || name.length() > 40 || !seen.add(name) || items.size() >= 4) {
                continue;
            }
            items.add(new String[]{name, price == null || price.isEmpty() ? "12000" : price});
        }
        return items;
    }

    // ---- 리뷰 ----

    private static final String[] TITLE_GOOD = {"또 오고 싶은 곳", "기대 이상이었어요", "부산 오면 꼭 들르세요", "재방문 의사 100%", "가족 외식으로 딱"};
    private static final String[] TITLE_OK = {"무난하게 괜찮아요", "한 번쯤 가볼 만해요", "가성비는 괜찮은 편"};
    private static final String[] TITLE_BAD = {"기대보다 아쉬웠어요", "웨이팅이 너무 길어요"};
    private static final String[] BODY_GOOD = {
            "%s가 특히 맛있었어요. 양도 넉넉하고 직원분들도 친절했습니다.",
            "%s 먹으러 일부러 찾아갔는데 후회 없었습니다. 재료가 신선하고 간이 딱 좋아요.",
            "점심시간에 갔더니 조금 기다렸지만 %s 맛을 보니 이해가 됐어요.",
            "부모님 모시고 갔는데 %s를 다들 좋아하셨어요. 주차는 조금 불편했어요."};
    private static final String[] BODY_OK = {
            "%s는 무난했고 가격도 적당했어요. 근처에 있으면 또 갈 것 같아요.",
            "분위기는 좋은데 %s 맛은 평범한 편이었어요."};
    private static final String[] BODY_BAD = {
            "%s가 생각보다 짜서 아쉬웠어요. 서비스는 괜찮았습니다.",
            "웨이팅이 40분 넘게 걸렸고 %s도 식어서 나왔어요."};

    private static void insertReviews(Connection c, Random random, Map<Long, List<String>> menus) throws Exception {
        long reviewId = 1;
        int deleted = 0;
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO REVIEW (id, store_id, author_id, title, body, rating, image_url, deleted_at, deleted_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, NULL, ?, ?, ?, ?)""")) {
            for (var entry : menus.entrySet()) {
                int count = random.nextInt(7);
                Set<Integer> authors = new HashSet<>();
                for (int k = 0; k < count; k++) {
                    int author = 2 + random.nextInt(USER_COUNT);
                    if (!authors.add(author)) {
                        continue;
                    }
                    int rating = rating(random);
                    String menu = entry.getValue().get(random.nextInt(entry.getValue().size()));
                    String[] titles = rating >= 4 ? TITLE_GOOD : rating == 3 ? TITLE_OK : TITLE_BAD;
                    String[] bodies = rating >= 4 ? BODY_GOOD : rating == 3 ? BODY_OK : BODY_BAD;
                    Instant created = NOW.minusSeconds(3600L * (24L * (1 + random.nextInt(180)) + random.nextInt(12)));
                    boolean remove = deleted < 3 && random.nextInt(40) == 0;
                    ps.setLong(1, reviewId++);
                    ps.setLong(2, entry.getKey());
                    ps.setLong(3, author);
                    ps.setString(4, titles[random.nextInt(titles.length)]);
                    ps.setString(5, String.format(bodies[random.nextInt(bodies.length)], menu));
                    ps.setInt(6, rating);
                    ps.setObject(7, remove ? OffsetDateTime.ofInstant(created.plusSeconds(86_400), ZoneOffset.UTC) : null);
                    if (remove) {
                        ps.setLong(8, author);
                        deleted++;
                    } else {
                        ps.setNull(8, java.sql.Types.BIGINT);
                    }
                    ps.setObject(9, OffsetDateTime.ofInstant(created, ZoneOffset.UTC));
                    ps.setObject(10, OffsetDateTime.ofInstant(created, ZoneOffset.UTC));
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    /** 5점 40% · 4점 35% · 3점 15% · 2점 7% · 1점 3%. */
    private static int rating(Random random) {
        int r = random.nextInt(100);
        return r < 40 ? 5 : r < 75 ? 4 : r < 90 ? 3 : r < 97 ? 2 : 1;
    }

    // ---- 내보내기 ----

    /** 시드 파일 하나에 담을 테이블. {@code minId}보다 작은 행은 앞 버전(V2 admin 등)에 있으므로 뺀다. */
    record SeedTable(String name, long minId) { }

    record SeedFile(String name, String header, List<SeedTable> tables) { }

    static final List<SeedFile> SEED_FILES = List.of(
            new SeedFile("V3__seed_stores.sql", """
                    -- RSIS 초기 데이터 V3: 매장 (InitialDataGenerator가 생성 — 손으로 고치지 않는다)
                    -- 가게 539: 부산맛집정보(15063472) 2026-11-27 실측 응답 전체. STORE_SOURCE_RECORD(UC_SEQ·해시)를 함께 넣어
                    --           이후 실제 공공데이터 동기화가 중복 없이 이어서 갱신한다. 사진이 없는 47곳은 고정 seed 대체 이미지.
                    """, List.of(new SeedTable("STORE", 1), new SeedTable("STORE_SOURCE_RECORD", 1))),
            new SeedFile("V4__seed_menus.sql", """
                    -- RSIS 초기 데이터 V4: 메뉴 (InitialDataGenerator가 생성 — 손으로 고치지 않는다)
                    -- 실측 대표 메뉴(가격 포함)를 우선 쓰고 업종별 메뉴로 가게당 3~5개를 채운다.
                    """, List.of(new SeedTable("MENU_ITEM", 1))),
            new SeedFile("V5__seed_reviews.sql", """
                    -- RSIS 초기 데이터 V5: 샘플 계정·리뷰 (InitialDataGenerator가 생성 — 손으로 고치지 않는다)
                    -- 계정: user1~user50(USER), 비밀번호는 아이디와 같고 PBKDF2 해시로만 저장. 리뷰는 고정 시드로 만든 가상 데이터.
                    """, List.of(new SeedTable("APP_USER", 2), new SeedTable("REVIEW", 1))));

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ssXXX");

    static String dump(Connection c, SeedFile file) throws Exception {
        StringBuilder out = new StringBuilder(file.header()).append('\n');
        for (SeedTable table : file.tables()) {
            out.append("-- ").append(table.name()).append('\n');
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT * FROM " + table.name() + " WHERE id >= " + table.minId() + " ORDER BY id")) {
                ResultSetMetaData md = rs.getMetaData();
                StringBuilder cols = new StringBuilder();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    cols.append(i > 1 ? ", " : "").append(md.getColumnName(i).toLowerCase());
                }
                while (rs.next()) {
                    out.append("INSERT INTO ").append(table.name()).append(" (").append(cols).append(") VALUES (");
                    for (int i = 1; i <= md.getColumnCount(); i++) {
                        out.append(i > 1 ? ", " : "").append(literal(rs, i, md.getColumnTypeName(i)));
                    }
                    out.append(");\n");
                }
            }
            out.append('\n');
        }
        // H2 IDENTITY는 ID를 직접 넣으면 증가하지 않으므로 파일마다 자기 테이블의 시작값을 옮긴다.
        out.append("-- 이후 앱에서 추가하는 행이 시드 ID와 겹치지 않게 ID 시작값을 옮긴다\n");
        for (SeedTable table : file.tables()) {
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT COALESCE(MAX(id), 0) + 1 FROM " + table.name())) {
                rs.next();
                out.append("ALTER TABLE ").append(table.name()).append(" ALTER COLUMN id")
                        .append(" RESTART WITH ").append(rs.getLong(1)).append(";\n");
            }
        }
        return out.toString();
    }

    private static String literal(ResultSet rs, int i, String type) throws Exception {
        Object v = rs.getObject(i);
        if (v == null) {
            return "NULL";
        }
        if (type.contains("TIME ZONE")) {
            return "TIMESTAMP WITH TIME ZONE '" + rs.getObject(i, OffsetDateTime.class).withOffsetSameInstant(ZoneOffset.UTC).format(TS) + "'";
        }
        if (v instanceof Boolean b) {
            return b ? "TRUE" : "FALSE";
        }
        if (v instanceof BigDecimal d) {
            return d.toPlainString();
        }
        if (v instanceof Number n) {
            return n.toString();
        }
        String text = v instanceof Clob clob ? clob.getSubString(1, (int) clob.length()) : v.toString();
        return "'" + text.replace("'", "''") + "'";
    }
}
