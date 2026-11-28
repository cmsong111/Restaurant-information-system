package org.example.rsis.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 백그라운드 실행기. EDT에서는 네트워크·DB·파일 I/O를 하지 않고 여기로 넘긴다.
 *
 * <table>
 *   <tr><th>실행기</th><th>구성</th><th>용도</th></tr>
 *   <tr><td>dbRead</td><td>3스레드, 큐 64</td><td>검색·상세·이력·SYS_PROPS 조회</td></tr>
 *   <tr><td>dbWrite</td><td>1스레드, 큐 128</td><td>동기화 반영·사용자 변경의 짧은 트랜잭션. 원격 응답을 기다리며 트랜잭션을 열어 두지 않는다.</td></tr>
 *   <tr><td>http</td><td>3스레드, 큐 32</td><td>공공 API 호출·파싱</td></tr>
 * </table>
 *
 * <p>큐가 가득 차면 {@link RejectedExecutionException}을 던진다({@code AbortPolicy}). 호출자는 이를 화면 오류 상태로 바꾼다.
 * {@code DiscardOldestPolicy}는 버려진 Future가 끝나지 않아 화면이 로딩 상태로 멈추므로 쓰지 않는다.
 * 이미지 전용 실행기의 대기열과 종료는 이미지 서비스가 관리한다.
 */
public final class AppExecutors {

    public record Sizes(int dbReadThreads, int dbReadQueue, int dbWriteQueue, int httpThreads, int httpQueue) {
        public static final Sizes DEFAULT = new Sizes(3, 64, 128, 3, 32);
    }

    private static final Logger log = LoggerFactory.getLogger(AppExecutors.class);

    private final ThreadPoolExecutor dbRead;
    private final ThreadPoolExecutor dbWrite;
    private final ThreadPoolExecutor http;
    private final ThreadPoolExecutor system;
    private final AtomicBoolean shuttingDown = new AtomicBoolean();

    public AppExecutors() {
        this(Sizes.DEFAULT);
    }

    public AppExecutors(Sizes sizes) {
        this.dbRead = pool("rsis-db-read", sizes.dbReadThreads(), sizes.dbReadQueue());
        this.dbWrite = pool("rsis-db-write", 1, sizes.dbWriteQueue());
        this.http = pool("rsis-http", sizes.httpThreads(), sizes.httpQueue());
        this.system = pool("rsis-system", 1, 4);
    }

    public ExecutorService dbRead() {
        return dbRead;
    }

    public ExecutorService dbWrite() {
        return dbWrite;
    }

    public ExecutorService http() {
        return http;
    }

    public ExecutorService system() {
        return system;
    }

    public boolean isShuttingDown() {
        return shuttingDown.get();
    }

    /** 종료 1단계: 새 작업 제출을 막는다. 이미 큐에 있는 작업은 아래 단계에서 처리한다. */
    public void beginShutdown() {
        if (shuttingDown.compareAndSet(false, true)) {
            dbRead.shutdown();
            http.shutdown();
            system.shutdownNow();
            dbWrite.shutdown();
        }
    }

    /**
     * 종료 4단계: 쓰기 실행기는 진행 중·대기 중인 짧은 트랜잭션을 마칠 때까지 기다리고,
     * 조회·HTTP 실행기는 즉시 중단한다. EDT에서 호출하지 않는다.
     *
     * @return 쓰기 작업이 제한 시간 안에 모두 끝났으면 true
     */
    public boolean awaitShutdown(long writeTimeout, TimeUnit unit) throws InterruptedException {
        beginShutdown();
        // 조회 스레드는 H2 파일 채널 보호를 위해 인터럽트하지 않고 대기 작업만 버린다.
        List<Runnable> droppedReads = drainQueue(dbRead);
        List<Runnable> droppedHttp = http.shutdownNow();
        boolean writesDone = dbWrite.awaitTermination(writeTimeout, unit);
        if (!writesDone) {
            log.warn("DB 쓰기 작업이 {} {} 안에 끝나지 않았습니다. 남은 작업 {}건", writeTimeout, unit, dbWrite.getQueue().size());
        }
        dbRead.awaitTermination(1, TimeUnit.SECONDS);
        system.awaitTermination(1, TimeUnit.SECONDS);
        log.info("실행기 종료: 버린 조회 {}건, 버린 HTTP {}건, 쓰기 완료={}", droppedReads.size(), droppedHttp.size(), writesDone);
        return writesDone;
    }

    private static List<Runnable> drainQueue(ThreadPoolExecutor executor) {
        List<Runnable> dropped = new java.util.ArrayList<>();
        executor.getQueue().drainTo(dropped);
        dropped.forEach(r -> {
            if (r instanceof java.util.concurrent.Future<?> f) {
                f.cancel(false);
            }
        });
        return dropped;
    }

    private static ThreadPoolExecutor pool(String name, int threads, int queueCapacity) {
        return new ThreadPoolExecutor(
                threads, threads, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                namedThreads(name),
                new ThreadPoolExecutor.AbortPolicy());
    }

    private static ThreadFactory namedThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        };
    }
}
