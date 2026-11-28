package org.example.rsis.domain.sync;

import org.example.rsis.domain.store.OverrideField;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * 출처 레코드 하나가 연결된 음식점의 어떤 대표값을 써도 되는지 정한다. DB·HTTP 없이 동작한다.
 *
 * <ol>
 *   <li>관리자가 수정한 필드({@code STORE_OVERRIDE})는 쓰지 않는다.</li>
 *   <li>출처에 값이 없으면 쓰지 않는다. 빈 값으로 기존 값을 지우지 않는다.</li>
 *   <li>현재 값이 비어 있으면 어느 출처든 채운다.</li>
 *   <li>아니면 이 출처가 그 음식점에 연결된 다른 출처보다 우선순위가 같거나 높을 때만 덮어쓴다.</li>
 * </ol>
 */
public final class StoreValueResolver {

    private final SourcePriority priority;

    public StoreValueResolver(SourcePriority priority) {
        this.priority = Objects.requireNonNull(priority, "priority");
    }

    /**
     * @param blank         음식점에서 현재 비어 있는 필드(대체 이미지는 빈 이미지로 본다)
     * @param overridden    관리자 수정 필드
     * @param linkedSources 음식점에 {@code LINKED}로 연결된 출처(이 레코드의 출처가 포함돼 있어도 된다)
     */
    public Set<StoreField> fieldsToWrite(ImportedStoreRecord record, Set<StoreField> blank,
                                         Set<OverrideField> overridden, Set<PublicDataSource> linkedSources) {
        Set<StoreField> write = EnumSet.noneOf(StoreField.class);
        for (StoreField field : StoreField.values()) {
            boolean locked = field.override().filter(overridden::contains).isPresent();
            if (locked || !field.presentIn(record)) {
                continue;
            }
            if (blank.contains(field) || outranksOthers(field, record.source(), linkedSources)) {
                write.add(field);
            }
        }
        return write;
    }

    private boolean outranksOthers(StoreField field, PublicDataSource source, Set<PublicDataSource> linkedSources) {
        int own = priority.rank(field, source);
        for (PublicDataSource other : linkedSources) {
            if (other != source && priority.rank(field, other) < own) {
                return false;
            }
        }
        return true;
    }
}
