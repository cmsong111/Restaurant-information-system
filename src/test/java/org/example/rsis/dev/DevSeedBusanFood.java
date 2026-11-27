package org.example.rsis.dev;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.bootstrap.SingleInstanceLock;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * 개발용: 테스트 리소스의 부산맛집 실측 응답(539건)을 실제 파서·반영 서비스로 로컬 H2에 넣는다.
 * 공공 API를 호출하지 않으며 출시 JAR에는 포함되지 않는다. 여러 번 실행해도 중복되지 않는다.
 *
 * <pre>
 * .\gradlew.bat devSeedBusanFood                          # 기본 DB(~/h2/restaurant-information-system)
 * .\gradlew.bat devSeedBusanFood -Drsis.db.path=D:\tmp\rsis # 다른 DB
 * </pre>
 * 앱이 실행 중이면 잠금 때문에 실패하니 앱을 먼저 닫는다.
 */
public final class DevSeedBusanFood {

    static final String RESOURCE_DIR = "/datago/busan-food/full/";
    static final int PAGES = 6;

    private DevSeedBusanFood() {
    }

    public static void main(String[] args) throws IOException {
        AppPaths paths = AppPaths.fromEnvironment();
        var lock = SingleInstanceLock.tryAcquire(paths.instanceLockFile());
        if (lock.isEmpty()) {
            System.err.println("앱이 실행 중입니다. 앱을 닫은 뒤 다시 실행하세요: " + paths.instanceLockFile());
            System.exit(1);
            return;
        }
        try (var held = lock.get()) {
            EntityManagerFactory emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open();
            try {
                var tx = new JpaTransactionRunner(emf);
                var service = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.systemDefaultZone());
                var result = service.apply(PublicDataSource.BUSAN_FOOD, loadAll());
                System.out.printf("부산맛집 적재 완료: 신규 %d, 변경 %d, 변경 없음 %d (DB: %s)%n",
                        result.inserted(), result.updated(), result.unchanged(), paths.databaseFile());
            } finally {
                emf.close();
            }
        }
    }

    static List<ImportedStoreRecord> loadAll() throws IOException {
        var parser = new BusanFoodResponseParser();
        List<ImportedStoreRecord> records = new ArrayList<>();
        for (int page = 1; page <= PAGES; page++) {
            records.addAll(parser.parse(read(RESOURCE_DIR + "page-" + page + ".json")).records());
        }
        return records;
    }

    static String read(String resource) throws IOException {
        try (InputStream in = DevSeedBusanFood.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("리소스가 없습니다: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
