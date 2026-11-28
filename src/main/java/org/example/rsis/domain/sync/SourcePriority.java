package org.example.rsis.domain.sync;

import java.util.List;

/**
 * 필드별 출처 우선순위. 한 음식점에 여러 출처가 연결되면 우선순위가 가장 높은 출처의 값이 대표값이 된다.
 * 기본 구현은 코드에 있다({@link DefaultSourcePriority}). 나중에 설정 기반 구현으로 바꿔 끼울 수 있게 인터페이스로 둔다.
 */
public interface SourcePriority {

    /** 앞에 있을수록 우선한다. 목록에 없는 출처는 빈 칸만 채운다. */
    List<PublicDataSource> order(StoreField field);

    /** 작을수록 우선. 목록에 없으면 {@link Integer#MAX_VALUE}. */
    default int rank(StoreField field, PublicDataSource source) {
        int index = order(field).indexOf(source);
        return index < 0 ? Integer.MAX_VALUE : index;
    }
}
