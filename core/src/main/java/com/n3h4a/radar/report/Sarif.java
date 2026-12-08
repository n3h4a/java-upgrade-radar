package com.n3h4a.radar.report;

import java.util.ArrayList;
import java.util.List;

import com.n3h4a.radar.Assessment;
import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.rules.Rule;

import static com.n3h4a.radar.report.RadarJson.str;

/** SARIF 2.1.0, so findings show up in GitHub code scanning and IDEs. Project-level findings have no location. */
public final class Sarif {

    private Sarif() {
    }

    public static String render(Assessment a, String version) {
        List<Rule> rules = new ArrayList<>();
        for (Finding f : a.findings) {
            if (!rules.contains(f.rule)) {
                rules.add(f.rule);
            }
        }
        StringBuilder b = new StringBuilder();
        b.append("{\n  \"$schema\": \"https://json.schemastore.org/sarif-2.1.0.json\",\n  \"version\": \"2.1.0\",\n");
        b.append("  \"runs\": [{\n    \"tool\": {\"driver\": {\"name\": \"java-upgrade-radar\", \"version\": ")
                .append(str(version)).append(", \"informationUri\": \"https://github.com/n3h4a/java-upgrade-radar\", \"rules\": [");
        for (int i = 0; i < rules.size(); i++) {
            Rule r = rules.get(i);
            b.append(i == 0 ? "\n" : ",\n");
            b.append("      {\"id\": ").append(str(r.id)).append(", \"name\": ").append(str(r.id.replace("-", "")))
                    .append(", \"shortDescription\": {\"text\": ").append(str(r.title)).append("}")
                    .append(", \"fullDescription\": {\"text\": ").append(str(r.why)).append("}")
                    .append(", \"help\": {\"text\": ").append(str(r.fix)).append("}")
                    .append(", \"defaultConfiguration\": {\"level\": ").append(str(level(r.severity.name()))).append("}")
                    .append(", \"properties\": {\"phase\": ").append(str(r.phase.name())).append(", \"area\": ")
                    .append(str(r.area)).append("}}");
        }
        b.append(rules.isEmpty() ? "]}},\n" : "\n    ]}},\n");
        b.append("    \"results\": [");
        boolean first = true;
        for (Finding f : a.findings) {
            b.append(first ? "\n" : ",\n");
            first = false;
            String msg = f.rule.title + (f.detail != null && !f.detail.isEmpty() ? ": " + f.detail : "");
            b.append("      {\"ruleId\": ").append(str(f.rule.id)).append(", \"level\": ").append(str(level(f.severity.name())))
                    .append(", \"message\": {\"text\": ").append(str(msg)).append("}");
            if (f.file != null) {
                b.append(", \"locations\": [{\"physicalLocation\": {\"artifactLocation\": {\"uri\": ").append(str(f.file))
                        .append("}, \"region\": {\"startLine\": ").append(Math.max(1, f.line)).append("}}}]");
            }
            b.append(", \"properties\": {\"phase\": ").append(str(f.phase.name())).append("}}");
        }
        b.append(first ? "]\n" : "\n    ]\n");
        b.append("  }]\n}\n");
        return b.toString();
    }

    static String level(String severity) {
        return switch (severity) {
            case "BLOCKER" -> "error";
            case "REQUIRED" -> "warning";
            default -> "note";
        };
    }
}
