package org.example.rsis.application.store;

import org.example.rsis.application.port.external.SourcePayloadDecoder;
import org.example.rsis.application.port.persistence.AdminStoreRepository;
import org.example.rsis.application.port.persistence.AdminStoreRepository.Row;
import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.ManualStore;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.StoreText;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SourcePriority;
import org.example.rsis.domain.sync.StoreField;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 관리자 매장 관리(Figma 25-676 · 70-1358). 관리자가 바꾼 값은 {@code STORE_OVERRIDE}에 남겨 재동기화가 덮어쓰지 않게 하고,
 * 공공데이터 원본 값을 함께 보여 줘 언제든 원본으로 되돌릴 수 있게 한다.
 *
 * <ul>
 *   <li>{@code STORE_ADMIN}: 자기가 매장 관리자({@code STORE_MANAGER})로 지정된 매장만 보고 고친다.</li>
 *   <li>{@code SYSTEM_ADMIN}: 모든 매장을 보고 고치며, 숨김·복구도 한다.</li>
 * </ul>
 * 모든 작업은 트랜잭션 안에서 DB 권한을 다시 확인한다.
 */
public final class AdminStoreService {

    /** 편집 칸 하나. {@code source}는 지금 연결된 공공데이터 출처 중 우선순위가 가장 높은 출처의 값. */
    public record FieldState(OverrideField field, String value, Optional<Instant> overriddenAt,
                             Optional<String> source, Optional<String> sourceLabel) {
        public boolean overridden() {
            return overriddenAt.isPresent();
        }
    }

    public record StoreForm(long id, String name, String district, String address, String category, String originType,
                            List<Certification> certifications, List<FieldState> fields, Optional<Instant> hiddenAt) {
        public Optional<FieldState> field(OverrideField key) {
            return fields.stream().filter(f -> f.field() == key).findFirst();
        }
    }

    /** @param changed 실제로 바뀐 칸 수 */
    public record SaveResult(StoreForm form, int changed) { }

    private final TransactionRunner tx;
    private final AccessGuard access;
    private final AdminStoreRepository stores;
    private final StoreCatalogRepository catalog;
    private final SourcePayloadDecoder decoder;
    private final SourcePriority priority;
    private final Clock clock;

    public AdminStoreService(TransactionRunner tx, AccessGuard access, AdminStoreRepository stores,
                             StoreCatalogRepository catalog, SourcePayloadDecoder decoder, SourcePriority priority, Clock clock) {
        this.tx = tx;
        this.access = access;
        this.stores = stores;
        this.catalog = catalog;
        this.decoder = decoder;
        this.priority = priority;
        this.clock = clock;
    }

    /** 관리 목록. 시스템 관리자는 전체, 매장 관리자는 자기 매장만. 숨긴 매장 목록은 시스템 관리자만. */
    public PageResult<Row> list(Optional<UserSession> session, String query, boolean hidden, PageRequest page) {
        return tx.readOnly(() -> {
            var role = access.requireStoreAdmin(session);
            boolean system = role == UserSession.Role.SYSTEM_ADMIN;
            if (hidden && !system) {
                throw new SecurityException("숨긴 매장은 시스템 관리자만 볼 수 있습니다.");
            }
            return stores.search(system ? Optional.empty() : Optional.of(session.orElseThrow().userId()), query, hidden, page);
        });
    }

    public Optional<StoreForm> load(Optional<UserSession> session, long storeId) {
        return tx.readOnly(() -> {
            requireEditor(session, storeId);
            return form(storeId);
        });
    }

    /**
     * 편집 값을 저장한다. 값이 비어 있거나 공공데이터 원본과 같으면 관리자 수정 표시를 지우고(원본을 따름),
     * 그 밖에는 관리자 수정값으로 저장해 재동기화가 덮어쓰지 않게 한다. 이미 같은 값인 칸은 건드리지 않는다.
     */
    public SaveResult save(Optional<UserSession> session, long storeId, Map<OverrideField, String> edits) {
        return tx.writeTx(() -> {
            requireEditor(session, storeId);
            StoreForm before = form(storeId).orElseThrow(() -> new IllegalStateException("매장이 없습니다."));
            Instant now = clock.instant();
            long userId = session.orElseThrow().userId();
            int changed = 0;
            for (var edit : edits.entrySet()) {
                FieldState current = before.field(edit.getKey()).orElseThrow();
                String value = StoreText.blankToNull(edit.getValue());
                if ("MANUAL".equals(before.originType())) {
                    if (!Objects.equals(value, current.value()) && !sameText(value, current.value())) {
                        stores.updateManualField(storeId, edit.getKey(), value, now);
                        changed++;
                    }
                    continue;
                }
                String source = current.source().orElse(null);
                // 한 줄 입력칸은 줄바꿈을 공백으로 바꾸므로 공백 차이는 같은 값으로 본다.
                boolean followSource = value == null || sameText(value, source);
                if (followSource) {
                    if (current.overridden() || !Objects.equals(current.value(), source)) {
                        stores.clearOverride(storeId, edit.getKey(), source, now);
                        changed++;
                    }
                } else if (!sameText(value, current.value())) {
                    stores.putOverride(storeId, edit.getKey(), value, userId, now);
                    changed++;
                }
            }
            return new SaveResult(form(storeId).orElseThrow(), changed);
        });
    }

    /** 한 칸을 공공데이터 원본으로 되돌린다("원본 복원"). */
    public StoreForm restoreField(Optional<UserSession> session, long storeId, OverrideField field) {
        return tx.writeTx(() -> {
            requireEditor(session, storeId);
            StoreForm before = form(storeId).orElseThrow(() -> new IllegalStateException("매장이 없습니다."));
            if ("MANUAL".equals(before.originType())) {
                throw new IllegalStateException("직접 등록한 매장에는 복원할 공공데이터가 없습니다.");
            }
            stores.clearOverride(storeId, field, before.field(field).flatMap(FieldState::source).orElse(null), clock.instant());
            return form(storeId).orElseThrow();
        });
    }

    /** 매장을 숨긴다(시스템 관리자). 숨긴 매장은 탐색에 나오지 않고 재동기화로 되살아나지 않는다. */
    public void hide(Optional<UserSession> session, long storeId) {
        tx.writeTx(() -> {
            access.requireSystemAdmin(session);
            catalog.hideStore(storeId, session.orElseThrow().userId(), clock.instant());
            return null;
        });
    }

    /** 숨긴 매장을 복구한다(시스템 관리자). */
    public void restore(Optional<UserSession> session, long storeId) {
        tx.writeTx(() -> {
            access.requireSystemAdmin(session);
            stores.restore(storeId, clock.instant());
            return null;
        });
    }

    static boolean sameText(String a, String b) {
        return a != null && b != null && a.replaceAll("\\s+", " ").strip().equals(b.replaceAll("\\s+", " ").strip());
    }

    public long register(Optional<UserSession> session, ManualStore store) {
        return tx.writeTx(() -> {
            access.requireStoreAdmin(session);
            return stores.register(store, session.orElseThrow().userId(), clock.instant());
        });
    }

    void requireEditor(Optional<UserSession> session, long storeId) {
        var role = access.requireStoreAdmin(session);
        if (role == UserSession.Role.STORE_ADMIN && !stores.manages(session.orElseThrow().userId(), storeId)) {
            throw new SecurityException("이 매장의 관리자가 아닙니다.");
        }
    }

    private Optional<StoreForm> form(long storeId) {
        return stores.find(storeId).map(s -> {
            Map<OverrideField, Source> sources = sourceValues(storeId);
            List<FieldState> fields = new ArrayList<>();
            for (OverrideField field : OverrideField.values()) {
                Source source = sources.get(field);
                fields.add(new FieldState(field, s.values().get(field), Optional.ofNullable(s.overridden().get(field)),
                        Optional.ofNullable(source).map(Source::value), Optional.ofNullable(source).map(Source::label)));
            }
            List<Certification> certs = new ArrayList<>();
            if (s.exemplary()) certs.add(Certification.EXEMPLARY);
            if (s.goodPrice()) certs.add(Certification.GOOD_PRICE);
            if (s.kidsCard()) certs.add(Certification.KIDS_CARD);
            if (s.busanFood()) certs.add(Certification.BUSAN_FOOD);
            return new StoreForm(s.id(), s.name(), s.district(), s.roadAddress(), s.category(), s.originType(),
                    certs, fields, s.hiddenAt());
        });
    }

    private record Source(String value, String label) { }

    /** 필드별로 연결된 출처 중 우선순위가 가장 높은 출처의 값(같은 출처가 여럿이면 대표 = 먼저 연결된 레코드). */
    private Map<OverrideField, Source> sourceValues(long storeId) {
        Map<PublicDataSource, ImportedStoreRecord> primary = new LinkedHashMap<>();
        for (var record : catalog.findLinkedRecords(storeId)) {
            if (!primary.containsKey(record.source())) {
                try {
                    primary.put(record.source(), decoder.decode(record.source(), record.payload()));
                } catch (RuntimeException e) {
                    // 해석할 수 없는 원본은 건너뛴다(편집은 계속 가능).
                }
            }
        }
        Map<OverrideField, Source> result = new EnumMap<>(OverrideField.class);
        for (StoreField storeField : StoreField.values()) {
            storeField.override().ifPresent(field -> {
                List<PublicDataSource> order = new ArrayList<>(priority.order(storeField));
                primary.keySet().stream().filter(s -> !order.contains(s)).forEach(order::add);
                for (PublicDataSource source : order) {
                    ImportedStoreRecord record = primary.get(source);
                    String value = record == null ? null : StoreText.blankToNull(valueOf(record, field));
                    if (value != null) {
                        result.put(field, new Source(value, source.displayName()));
                        return;
                    }
                }
            });
        }
        return result;
    }

    private static String valueOf(ImportedStoreRecord r, OverrideField field) {
        return switch (field) {
            case PHONE -> r.phone();
            case BUSINESS_HOURS -> r.businessHours();
            case DESCRIPTION -> r.description();
            case IMAGE_URL -> r.imageUrl();
            case REPRESENTATIVE_MENU -> r.representativeMenu();
        };
    }
}
