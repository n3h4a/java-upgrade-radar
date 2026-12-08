package com.n3h4a.radar.model;

import com.n3h4a.radar.rules.Rule;

/** One place where a rule applies. A null file means the finding is about the project as a whole. */
public final class Finding {
    public final Rule rule;
    public final Phase phase;
    public final Severity severity;
    public final String file;
    public final int line;
    /** The offending line or value, trimmed. */
    public final String evidence;
    /** A sentence specific to this occurrence, e.g. "lombok 1.18.20 -> 1.18.30 or later". */
    public final String detail;
    public final String module;

    public Finding(Rule rule, Phase phase, Severity severity, String file, int line, String evidence, String detail,
            String module) {
        this.rule = rule;
        this.phase = phase;
        this.severity = severity;
        this.file = file;
        this.line = line;
        this.evidence = evidence == null ? "" : (evidence.length() > 160 ? evidence.substring(0, 157) + "..." : evidence);
        this.detail = detail;
        this.module = module;
    }

    public Finding(Rule rule, String file, int line, String evidence, String detail, String module) {
        this(rule, rule.phase, rule.severity, file, line, evidence, detail, module);
    }
}
