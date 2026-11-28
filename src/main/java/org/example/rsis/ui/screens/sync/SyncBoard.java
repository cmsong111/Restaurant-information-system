package org.example.rsis.ui.screens.sync;

import org.example.rsis.application.sync.PublicDataSyncService.Progress;
import org.example.rsis.domain.sync.PublicDataSource;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 앱이 소유하는 출처별 동기화 진행 상태. 화면을 떠나도 유지되며, 카드는 자기 출처 값만 구독한다.
 *
 * @param last 가장 최근에 바뀐 출처의 진행 상태(카탈로그 갱신 알림용)
 */
public record SyncBoard(Map<PublicDataSource, Progress> bySource, Optional<Progress> last) {

    public SyncBoard {
        bySource = Map.copyOf(bySource);
    }

    public static SyncBoard initial(List<PublicDataSource> sources) {
        var map = new EnumMap<PublicDataSource, Progress>(PublicDataSource.class);
        sources.forEach(source -> map.put(source, Progress.idle(source)));
        return new SyncBoard(map, Optional.empty());
    }

    public SyncBoard with(Progress progress) {
        var map = new EnumMap<PublicDataSource, Progress>(PublicDataSource.class);
        map.putAll(bySource);
        map.put(progress.source(), progress);
        return new SyncBoard(map, Optional.of(progress));
    }

    public Progress of(PublicDataSource source) {
        return bySource.getOrDefault(source, Progress.idle(source));
    }
}
