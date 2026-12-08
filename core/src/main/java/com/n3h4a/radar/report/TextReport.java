package com.n3h4a.radar.report;

import java.util.List;

import com.n3h4a.radar.Assessment;
import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;

/** Plain-text report for the terminal. ASCII only, so it prints the same on every console. */
public final class TextReport {

    private TextReport() {
    }

    /** @param examples findings to show per rule (0 = none, negative = all) */
    public static String render(Assessment a, String title, int examples) {
        StringBuilder b = new StringBuilder();
        b.append("java-upgrade-radar - ").append(title).append("\n\n");
        b.append("  Today     ").append(Fmt.stack(a)).append('\n');
        b.append("  Target    ").append(Fmt.target(a)).append('\n');
        b.append("  Codebase  ").append(Fmt.plural(a.modules.size(), "module")).append(", ")
                .append(Fmt.plural(a.sourceFiles, "source file")).append(" (").append(a.testFiles).append(" tests), ")
                .append(a.linesOfCode).append(" lines\n\n");
        int blockers = a.count(Severity.BLOCKER);
        int required = a.count(Severity.REQUIRED);
        b.append("  Verdict   ").append(a.size()).append(" upgrade: ").append(Fmt.plural(blockers, "blocker")).append(", ")
                .append(Fmt.plural(required, "required change")).append(" in ")
                .append(Fmt.plural(a.filesToChange().size(), "file")).append('\n');
        b.append("  Effort    ").append(Fmt.whole(a.lowDays())).append("-").append(Fmt.whole(a.highDays()))
                .append(" person-days (").append(Fmt.whole(a.totalHours())).append(" h by hand, ")
                .append(Fmt.whole(a.totalHoursAutomated())).append(" h with OpenRewrite; both include ")
                .append(Fmt.whole(a.testHours)).append(" h of testing)\n");
        if (a.advisedHours > 0) {
            b.append("            plus ").append(Fmt.whole(a.advisedHours)).append(" h of advised clean-up\n");
        }
        for (Phase p : Phase.values()) {
            List<Assessment.RuleSummary> rules = a.summaries(p);
            if (rules.isEmpty()) {
                continue;
            }
            b.append('\n').append(Fmt.pad(p.title, 62)).append(Fmt.padLeft(Fmt.one(a.phaseHours(p)) + " h", 10)).append('\n');
            for (Assessment.RuleSummary s : rules) {
                b.append("  ").append(Fmt.pad(s.severity.name(), 9)).append(Fmt.pad(s.rule.id, 30))
                        .append(Fmt.padLeft(Fmt.plural(s.files.size(), "file"), 10))
                        .append(Fmt.padLeft(Fmt.plural(s.hits, "hit"), 10))
                        .append(Fmt.padLeft(Fmt.one(s.hours) + " h", 10)).append('\n');
                b.append("           ").append(s.rule.title).append('\n');
                List<Finding> fs = a.findings(s);
                int n = examples < 0 ? fs.size() : Math.min(examples, fs.size());
                for (int i = 0; i < n; i++) {
                    Finding f = fs.get(i);
                    b.append("             ").append(f.file == null ? "(project)" : f.file + (f.line > 0 ? ":" + f.line : ""));
                    String shown = f.detail != null ? f.detail : f.evidence;
                    if (shown != null && !shown.isEmpty()) {
                        b.append("  ").append(shown);
                    }
                    b.append('\n');
                }
                if (n < fs.size() && examples > 0) {
                    b.append("             ... ").append(fs.size() - n).append(" more\n");
                }
            }
        }
        if (a.waves.size() > 1 || a.modules.size() > 1) {
            b.append("\nUpgrade order (each wave only depends on earlier ones)\n");
            for (int i = 0; i < a.waves.size(); i++) {
                b.append("  Wave ").append(i + 1).append("  ").append(String.join(", ", a.waves.get(i))).append('\n');
            }
        }
        List<String> recipes = Fmt.recipes(a);
        if (!recipes.isEmpty()) {
            b.append("\nAutomate the mechanical part first (OpenRewrite)\n  ").append(Fmt.rewriteCommand(recipes)).append('\n');
        }
        if (!a.problems.isEmpty()) {
            b.append("\nCould not read\n");
            for (String p : a.problems) {
                b.append("  ").append(p).append('\n');
            }
        }
        return b.toString();
    }
}
