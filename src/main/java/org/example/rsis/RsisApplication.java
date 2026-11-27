package org.example.rsis;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.bootstrap.DatabaseInitFailure;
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
import java.util.List;

/**
 * refactor-v2 Fat JAR 진입점.
 *
 * <p>Phase 1-A 골격: DB를 연 뒤 빈 메인 창을 띄운다. 조립은 이후 {@code ApplicationContext},
 * 종료 순서는 {@code ShutdownCoordinator}로 옮긴다.
 */
public final class RsisApplication {

    private static final Logger log = LoggerFactory.getLogger(RsisApplication.class);

    private RsisApplication() {
    }

    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> log.error("처리되지 않은 예외 ({})", thread.getName(), error));

        AppPaths paths = AppPaths.fromEnvironment();
        log.info("RSIS 시작: DB={}, 앱 홈={}", paths.databaseFile(), paths.appHome());

        EntityManagerFactory emf;
        try {
            emf = new DatabaseBootstrap(paths, List.of()).open();
        } catch (DatabaseInitFailure failure) {
            log.error("DB 초기화 실패: {}", failure.kind(), failure);
            showStartupFailureAndExit(failure);
            return;
        }

        SwingUtilities.invokeLater(() -> showMainFrame(paths, emf));
    }

    private static void showMainFrame(AppPaths paths, EntityManagerFactory emf) {
        JFrame frame = new JFrame("음식점 정보 시스템");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.getContentPane().add(
                new JLabel("DB 준비 완료: " + paths.databaseFile(), SwingConstants.CENTER),
                BorderLayout.CENTER);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                frame.setVisible(false);
                // EDT에서 DB를 닫지 않는다.
                Thread shutdown = new Thread(() -> {
                    emf.close();
                    log.info("RSIS 종료");
                    SwingUtilities.invokeLater(() -> {
                        frame.dispose();
                        System.exit(0);
                    });
                }, "rsis-shutdown");
                shutdown.start();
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
        String message = reason + "\n\nDB 파일: " + failure.databaseFile();
        try {
            SwingUtilities.invokeAndWait(() -> JOptionPane.showMessageDialog(
                    null, message, "DB를 열 수 없습니다", JOptionPane.ERROR_MESSAGE));
        } catch (Exception dialogError) {
            log.error("오류 대화상자 표시 실패", dialogError);
        }
        System.exit(1);
    }
}
