package org.example.rsis.ui.state;

import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 빠르게 연속되는 조회에서 마지막 요청의 결과만 반영하게 한다.
 *
 * <pre>{@code
 * long token = gate.nextToken();                 // 이전 요청 취소
 * gate.track(executor.submit(() -> {
 *     var result = service.search(criteria);
 *     SwingUtilities.invokeLater(() -> {
 *         if (!gate.isLatest(token)) return;     // 늦게 도착한 응답 무시
 *         store.update(s -> s.withResult(result));
 *     });
 * }));
 * }</pre>
 *
 * <p><b>H2 주의</b>: H2 파일 DB를 읽는 스레드를 인터럽트하면 파일 채널이 닫혀 DB 전체가 닫힐 수 있다.
 * DB 조회용 게이트는 {@link #forDatabase()}(인터럽트 없음), HTTP·이미지용은 {@link #forNetwork()}를 쓴다.
 */
public final class RequestGate {

    private final AtomicLong sequence = new AtomicLong();
    private final boolean interruptOnCancel;
    private volatile Future<?> inFlight;

    private RequestGate(boolean interruptOnCancel) {
        this.interruptOnCancel = interruptOnCancel;
    }

    public static RequestGate forDatabase() {
        return new RequestGate(false);
    }

    public static RequestGate forNetwork() {
        return new RequestGate(true);
    }

    /** 진행 중인 요청을 취소하고 새 요청 토큰을 발급한다. */
    public long nextToken() {
        Future<?> previous = inFlight;
        if (previous != null) {
            previous.cancel(interruptOnCancel);
        }
        return sequence.incrementAndGet();
    }

    public void track(Future<?> future) {
        this.inFlight = future;
    }

    public boolean isLatest(long token) {
        return sequence.get() == token;
    }

    /** 화면을 떠날 때 호출한다. 이후 도착하는 모든 응답이 무시된다. */
    public void cancelCurrent() {
        nextToken();
        inFlight = null;
    }
}
