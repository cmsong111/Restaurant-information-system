package org.example.rsis;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.bootstrap.AppExecutors;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.bootstrap.DatabaseInitFailure;
import org.example.rsis.bootstrap.ShutdownCoordinator;
import org.example.rsis.bootstrap.SingleInstanceLock;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * refactor-v2 Fat JAR 진입점.
 *
 * <p>Phase 1 골격: 단일 인스턴스 잠금 → DB 열기 → 빈 메인 창. 조립은 이후 {@code ApplicationContext},
 * 종료 순서는 {@code ShutdownCoordinator}로 옮긴다.
 */
public final class RsisApplication {

    private static final Logger log = LoggerFactory.getLogger(RsisApplication.class);

    /** 프로세스가 끝날 때까지 잠금을 유지하기 위해 참조를 보관한다. */
    private static SingleInstanceLock instanceLock;

    private RsisApplication() {
    }

    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> log.error("처리되지 않은 예외 ({})", thread.getName(), error));

        AppPaths paths = AppPaths.fromEnvironment();
        log.info("RSIS 시작: DB={}, 앱 홈={}", paths.databaseFile(), paths.appHome());

        try {
            var acquired = SingleInstanceLock.tryAcquire(paths.instanceLockFile());
            if (acquired.isEmpty()) {
                log.warn("이미 실행 중인 인스턴스가 있어 종료합니다: {}", paths.instanceLockFile());
                showMessageAndExit("음식점 정보 시스템이 이미 실행 중입니다.",
                        "이미 실행 중", JOptionPane.INFORMATION_MESSAGE, 0);
                return;
            }
            instanceLock = acquired.get();
        } catch (IOException e) {
            log.error("실행 잠금 파일을 만들 수 없습니다: {}", paths.instanceLockFile(), e);
            showMessageAndExit("앱 폴더에 쓸 수 없습니다.\n\n폴더: " + paths.appHome(),
                    "시작할 수 없습니다", JOptionPane.ERROR_MESSAGE, 1);
            return;
        }

        EntityManagerFactory emf;
        try {
            emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open();
        } catch (DatabaseInitFailure failure) {
            log.error("DB 초기화 실패: {}", failure.kind(), failure);
            showStartupFailureAndExit(failure);
            return;
        }

        AppExecutors executors = new AppExecutors();
        ShutdownCoordinator shutdown = new ShutdownCoordinator()
                .register("신규 작업 차단", executors::beginShutdown)
                .register("실행기 종료", () -> executors.awaitShutdown(5, TimeUnit.SECONDS))
                .register("DB 종료", emf::close)
                .register("실행 잠금 해제", instanceLock::close);
        shutdown.installShutdownHook(emf::close);

        SwingUtilities.invokeLater(() -> showMainFrame(paths, shutdown));
    }

    private static void showMainFrame(AppPaths paths, ShutdownCoordinator shutdown) {
        JFrame frame = new JFrame("음식점 정보 시스템");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.getContentPane().add(
                new JLabel("DB 준비 완료: " + paths.databaseFile(), SwingConstants.CENTER),
                BorderLayout.CENTER);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                frame.setVisible(false);
                // 종료 단계는 rsis-shutdown 스레드에서 실행한다. EDT에서 대기하지 않는다.
                shutdown.startAsync(() -> SwingUtilities.invokeLater(() -> {
                    log.info("RSIS 종료");
                    frame.dispose();
                    System.exit(0);
                }));
            }
        });
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        log.info("메인 창 표시");
    }

    private static void showStartupFailureAndExit(DatabaseInitFailure failure) {
        String reason = switch (failure.kind()) {
            case LOCKED_OR_READONLY -> "다른 프로그램이 DB를 사용 중이거나 파일에 쓸 수 없습니다.";
            case MIGRATION_FAILED -> "DB 구조를 갱신하는 중 오류가 발생했습니다.";
            case MIGRATION_MISMATCH -> "DB가 이 앱 버전과 맞지 않습니다. 더 새 버전의 앱으로 만든 DB일 수 있습니다.";
            case SCHEMA_MISMATCH -> "DB 구조가 앱이 기대하는 구조와 다릅니다.";
            case UNKNOWN -> "DB를 여는 중 알 수 없는 오류가 발생했습니다.";
        };
        showMessageAndExit(reason + "\n\nDB 파일: " + failure.databaseFile(),
                "DB를 열 수 없습니다", JOptionPane.ERROR_MESSAGE, 1);
    }

    /** 메인 창을 만들기 전의 시작 실패 안내. 헤드리스 환경에서는 로그만 남기고 종료한다. */
    private static void showMessageAndExit(String message, String title, int messageType, int exitCode) {
        try {
            SwingUtilities.invokeAndWait(() -> JOptionPane.showMessageDialog(null, message, title, messageType));
        } catch (Exception dialogError) {
            log.error("안내 대화상자 표시 실패", dialogError);
        }
        System.exit(exitCode);
    }
}
