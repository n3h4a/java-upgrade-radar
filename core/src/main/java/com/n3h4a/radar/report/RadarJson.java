package com.n3h4a.radar.report;

import java.util.List;

import com.n3h4a.radar.Assessment;
import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;

/**
 * The JSON form of an assessment. Lives in the core so the command line and the browser demo produce the same
 * document.
 */
public final class RadarJson {

    private RadarJson() {
    }

    public static String render(Assessment a, String version) {
        StringBuilder b = new StringBuilder();
        b.append("{\n  \"tool\": \"java-upgrade-radar\",\n  \"version\": ").append(str(version)).append(",\n");
        b.append("  \"target\": {\"java\": ").append(a.targetJava).append(", \"label\": ").append(str(Fmt.target(a)))
                .append("},\n");
        b.append("  \"current\": {\"java\": ").append(a.currentJava).append(", \"springBoot\": ").append(str(a.currentBoot))
                .append(", \"springCloud\": ").append(str(a.currentSpringCloud)).append(", \"label\": ")
                .append(str(Fmt.stack(a))).append("},\n");
        b.append("  \"codebase\": {\"modules\": ").append(a.modules.size()).append(", \"sourceFiles\": ").append(a.sourceFiles)
                .append(", \"testFiles\": ").append(a.testFiles).append(", \"linesOfCode\": ").append(a.linesOfCode)
                .append("},\n");
        b.append("  \"summary\": {\"blockers\": ").append(a.count(Severity.BLOCKER))
                .append(", \"required\": ").append(a.count(Severity.REQUIRED))
                .append(", \"advised\": ").append(a.count(Severity.ADVISED))
                .append(", \"filesToChange\": ").append(a.filesToChange().size())
                .append(", \"changeHours\": ").append(Fmt.one(a.changeHours))
                .append(", \"changeHoursWithRecipes\": ").append(Fmt.one(a.changeHoursAutomated))
                .append(", \"testHours\": ").append(Fmt.one(a.testHours))
                .append(", \"advisedHours\": ").append(Fmt.one(a.advisedHours))
                .append(", \"totalHours\": ").append(Fmt.one(a.totalHours()))
                .append(", \"totalHoursWithRecipes\": ").append(Fmt.one(a.totalHoursAutomated()))
                .append(", \"lowDays\": ").append(Fmt.one(a.lowDays()))
                .append(", \"highDays\": ").append(Fmt.one(a.highDays()))
                .append(", \"size\": ").append(str(a.size())).append("},\n");
        b.append("  \"phases\": [");
        boolean first = true;
        for (Phase p : Phase.values()) {
            if (a.summaries(p).isEmpty()) {
                continue;
            }
            b.append(first ? "\n" : ",\n");
            first = false;
            b.append("    {\"id\": ").append(str(p.name())).append(", \"title\": ").append(str(p.title))
                    .append(", \"description\": ").append(str(p.description)).append(", \"hours\": ")
                    .append(Fmt.one(a.phaseHours(p))).append(", \"rules\": [");
            List<Assessment.RuleSummary> rules = a.summaries(p);
            for (int i = 0; i < rules.size(); i++) {
                Assessment.RuleSummary s = rules.get(i);
                b.append(i == 0 ? "\n" : ",\n");
                b.append("      {\"id\": ").append(str(s.rule.id)).append(", \"title\": ").append(str(s.rule.title))
                        .append(", \"area\": ").append(str(s.rule.area)).append(", \"severity\": ")
                        .append(str(s.severity.name())).append(", \"files\": ").append(s.files.size())
                        .append(", \"hits\": ").append(s.hits).append(", \"hours\": ").append(Fmt.one(s.hours))
                        .append(", \"hoursWithRecipe\": ").append(Fmt.one(s.automatedHours))
                        .append(", \"recipe\": ").append(str(s.rule.recipe)).append(", \"why\": ").append(str(s.rule.why))
                        .append(", \"fix\": ").append(str(s.rule.fix)).append("}");
            }
            b.append(rules.isEmpty() ? "]}" : "\n    ]}");
        }
        b.append(first ? "],\n" : "\n  ],\n");
        b.append("  \"modules\": [");
        for (int i = 0; i < a.modules.size(); i++) {
            Module m = a.modules.get(i);
            b.append(i == 0 ? "\n" : ",\n");
            b.append("    {\"name\": ").append(str(m.name())).append(", \"build\": ").append(str(m.build.name()))
                    .append(", \"file\": ").append(str(m.file)).append(", \"java\": ").append(m.javaVersion)
                    .append(", \"springBoot\": ").append(str(m.bootVersion)).append(", \"dependsOn\": ")
                    .append(list(m.internalDeps)).append("}");
        }
        b.append(a.modules.isEmpty() ? "],\n" : "\n  ],\n");
        b.append("  \"waves\": [");
        for (int i = 0; i < a.waves.size(); i++) {
            b.append(i == 0 ? "" : ", ").append(list(a.waves.get(i)));
        }
        b.append("],\n");
        b.append("  \"recipes\": ").append(list(Fmt.recipes(a))).append(",\n");
        b.append("  \"findings\": [");
        for (int i = 0; i < a.findings.size(); i++) {
            Finding f = a.findings.get(i);
            b.append(i == 0 ? "\n" : ",\n");
            b.append("    {\"rule\": ").append(str(f.rule.id)).append(", \"phase\": ").append(str(f.phase.name()))
                    .append(", \"severity\": ").append(str(f.severity.name())).append(", \"file\": ").append(str(f.file))
                    .append(", \"line\": ").append(f.line).append(", \"evidence\": ").append(str(f.evidence))
                    .append(", \"detail\": ").append(str(f.detail)).append(", \"module\": ").append(str(f.module))
                    .append("}");
        }
        b.append(a.findings.isEmpty() ? "],\n" : "\n  ],\n");
        b.append("  \"problems\": ").append(list(a.problems)).append("\n}\n");
        return b.toString();
    }

    static String list(List<String> items) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            b.append(i == 0 ? "" : ", ").append(str(items.get(i)));
        }
        return b.append("]").toString();
    }

    public static String str(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) {
                        String hex = Integer.toHexString(c);
                        b.append("\\u");
                        for (int k = hex.length(); k < 4; k++) {
                            b.append('0');
                        }
                        b.append(hex);
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }
}
