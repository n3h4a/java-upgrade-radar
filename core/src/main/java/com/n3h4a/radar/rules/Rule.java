package com.n3h4a.radar.rules;

import java.util.ArrayList;
import java.util.List;

import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;

/** One thing that has to change (or should) on the way to Java 21 and Spring Boot 3. */
public final class Rule {

    public final String id;
    public final String title;
    public final String area;
    public final Phase phase;
    public final Severity severity;
    /** What goes wrong if it is left alone. */
    public final String why;
    /** What to do instead. */
    public final String fix;
    /** The OpenRewrite recipe that automates it (or most of it), or null. */
    public final String recipe;
    /** One-off cost when the rule fires at all, e.g. changing a dependency and re-testing. */
    public final double setupHours;
    /** Cost per affected file (opening it, understanding it, retesting it). */
    public final double minutesPerFile;
    /** Cost per occurrence inside a file. */
    public final double minutesPerHit;
    /** Code patterns this rule looks for in Java/Kotlin sources (see JavaChecks); empty for non-code rules. */
    public final List<String> patterns = new ArrayList<>();
    public final List<String> excludes = new ArrayList<>();
    public boolean testsOnly;
    public boolean mainOnly;
    /** The per-hit cost is project work (a version step), so it scales with the size of the codebase. */
    public boolean perProject;

    Rule(String id, String area, Phase phase, Severity severity, String title, String why, String fix, String recipe,
            double setupHours, double minutesPerFile, double minutesPerHit) {
        this.id = id;
        this.area = area;
        this.phase = phase;
        this.severity = severity;
        this.title = title;
        this.why = why;
        this.fix = fix;
        this.recipe = recipe;
        this.setupHours = setupHours;
        this.minutesPerFile = minutesPerFile;
        this.minutesPerHit = minutesPerHit;
    }

    Rule match(String... p) {
        for (String s : p) {
            patterns.add(s);
        }
        return this;
    }

    Rule except(String... p) {
        for (String s : p) {
            excludes.add(s);
        }
        return this;
    }

    public boolean automatable() {
        return recipe != null;
    }

    Rule perProject() {
        perProject = true;
        return this;
    }
}
