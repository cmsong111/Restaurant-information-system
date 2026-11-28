package org.example.rsis.ui.screens.startup;

import java.nio.file.Path;
import java.util.List;

/** 부팅에 실패한 뒤에도 DB 없이 표시할 수 있는 화면 모델. */
public record StartupDiagnostic(String code, Severity severity, String title, String description,
                                List<Detail> details, String suggestion, String footer,
                                String actionLabel, Path actionFolder, int exitCode) {
    public enum Severity { INFO, WARNING, ERROR }
    public record Detail(String label, String value) { }

    public StartupDiagnostic {
        details = List.copyOf(details);
    }

    public String copyText() {
        var result = new StringBuilder().append(code).append(" · ").append(title).append('\n');
        details.forEach(detail -> result.append(detail.label()).append(" — ").append(detail.value()).append('\n'));
        return result.toString();
    }
}
