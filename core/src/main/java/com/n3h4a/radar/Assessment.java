package com.n3h4a.radar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;
import com.n3h4a.radar.rules.Rule;

/** What the radar found, what it will cost, and the order to do it in. */
public final class Assessment {

    /** Focused engineering hours in a working day. */
    public static final double HOURS_PER_DAY = 6;
    /** Regression testing and verification, as a share of the change effort. */
    public static final double TEST_SHARE = 0.4;
    /** Full regression pass for the whole application, plus per-module smoke testing. */
    public static final double TEST_BASE_HOURS = 8;
    public static final double TEST_HOURS_PER_MODULE = 2;
    /** How much of the mechanical work an OpenRewrite recipe removes; the rest is review and fixing what it missed. */
    public static final double AUTOMATION_SAVING = 0.75;
    /** Lines of code at which fixed costs (rule setup, version steps, the regression base) count in full. */
    public static final double REFERENCE_LINES = 20000;

    /**
     * Fixed costs grow with the codebase, but not linearly: sqrt(lines / 20,000), kept between 0.25 and 3.
     * A 2,000-line service pays about a third of the reference cost, a 500,000-line system three times it.
     */
    public static double sizeFactor(int linesOfCode) {
        return Math.max(0.25, Math.min(3.0, Math.sqrt(linesOfCode / REFERENCE_LINES)));
    }

    /** One rule's findings rolled up, with its effort. */
    public static final class RuleSummary {
        public final Rule rule;
        public final Phase phase;
        public Severity severity;
        public final Set<String> files = new LinkedHashSet<>();
        public int hits;
        public double hours;
        public double automatedHours;

        RuleSummary(Rule rule, Phase phase, Severity severity) {
            this.rule = rule;
            this.phase = phase;
            this.severity = severity;
        }
    }

    public final int targetJava;
    public final List<Module> modules = new ArrayList<>();
    public final List<Finding> findings = new ArrayList<>();
    public final List<String> problems = new ArrayList<>();
    public int currentJava = -1;
    /** Highest Java level among the modules; differs from currentJava when modules target different levels. */
    public int currentJavaHighest = -1;
    public String currentBoot;
    public String currentSpringCloud;
    public int sourceFiles;
    public int testFiles;
    public int linesOfCode;

    public final List<RuleSummary> summaries = new ArrayList<>();
    /** Required work (blockers and required changes), in hours. */
    public double changeHours;
    public double changeHoursAutomated;
    public double testHours;
    /** Optional (advised) work, in hours. */
    public double advisedHours;
    /** Modules in the order to upgrade them, libraries first; each entry is a wave of modules that can go together. */
    public final List<List<String>> waves = new ArrayList<>();

    Assessment(int targetJava) {
        this.targetJava = targetJava;
    }

    public int count(Severity s) {
        int n = 0;
        for (Finding f : findings) {
            if (f.severity == s) {
                n++;
            }
        }
        return n;
    }

    public double totalHours() {
        return changeHours + testHours;
    }

    public double totalHoursAutomated() {
        return changeHoursAutomated + testHours;
    }

    /** A range, because an estimate made from code alone is never a single number. */
    public double lowDays() {
        return totalHoursAutomated() * 0.8 / HOURS_PER_DAY;
    }

    public double highDays() {
        return totalHours() * 1.5 / HOURS_PER_DAY;
    }

    public String size() {
        double h = totalHours();
        return h < 40 ? "Small" : h < 160 ? "Medium" : h < 480 ? "Large" : "Very large";
    }

    public List<RuleSummary> summaries(Phase phase) {
        List<RuleSummary> out = new ArrayList<>();
        for (RuleSummary s : summaries) {
            if (s.phase == phase) {
                out.add(s);
            }
        }
        return out;
    }

    public double phaseHours(Phase phase) {
        double h = 0;
        for (RuleSummary s : summaries(phase)) {
            if (s.severity != Severity.ADVISED) {
                h += s.hours;
            }
        }
        return h;
    }

    public List<Finding> findings(RuleSummary s) {
        List<Finding> out = new ArrayList<>();
        for (Finding f : findings) {
            if (f.rule == s.rule && f.phase == s.phase) {
                out.add(f);
            }
        }
        return out;
    }

    /** Files the radar says must change (blocker or required findings), for comparing with a real migration. */
    public Set<String> filesToChange() {
        return filesToChange(Phase.CLEANUP);
    }

    /** Same as {@link #filesToChange()} but only for phases up to and including {@code last}. */
    public Set<String> filesToChange(Phase last) {
        Set<String> out = new LinkedHashSet<>();
        for (Finding f : findings) {
            if (f.file != null && f.severity != Severity.ADVISED && f.phase.compareTo(last) <= 0) {
                out.add(f.file);
            }
        }
        return out;
    }

    void finish() {
        // the same pom line can be reached from several modules (a shared version property): keep one finding
        Set<String> seen = new java.util.HashSet<>();
        findings.removeIf(f -> !seen.add(f.rule.id + "|" + f.phase + "|" + f.file + "|" + f.line + "|" + f.detail));
        findings.sort((x, y) -> {
            int c = x.phase.compareTo(y.phase);
            if (c == 0) {
                c = x.severity.compareTo(y.severity);
            }
            if (c == 0) {
                c = x.rule.id.compareTo(y.rule.id);
            }
            if (c == 0) {
                c = String.valueOf(x.file).compareTo(String.valueOf(y.file));
            }
            return c != 0 ? c : x.line - y.line;
        });
        Map<String, RuleSummary> byKey = new LinkedHashMap<>();
        for (Finding f : findings) {
            String key = f.rule.id + "|" + f.phase;
            RuleSummary s = byKey.get(key);
            if (s == null) {
                s = new RuleSummary(f.rule, f.phase, f.severity);
                byKey.put(key, s);
            }
            if (f.severity.compareTo(s.severity) < 0) {
                s.severity = f.severity;
            }
            if (f.file != null) {
                s.files.add(f.file);
            }
            s.hits++;
        }
        int modulesWithCode = 0;
        double scale = sizeFactor(linesOfCode);
        for (RuleSummary s : byKey.values()) {
            Rule r = s.rule;
            double perHit = r.perProject ? r.minutesPerHit * scale : r.minutesPerHit;
            double work = (s.files.size() * r.minutesPerFile + s.hits * perHit) / 60.0;
            double setup = r.setupHours * scale;
            s.hours = setup + work;
            s.automatedHours = r.automatable() ? setup * 0.5 + work * (1 - AUTOMATION_SAVING) : s.hours;
            summaries.add(s);
            if (s.severity == Severity.ADVISED) {
                advisedHours += s.hours;
            } else {
                changeHours += s.hours;
                changeHoursAutomated += s.automatedHours;
            }
        }
        for (Module m : modules) {
            if (!m.packaging.equals("pom")) {
                modulesWithCode++;
            }
        }
        if (changeHours > 0) {
            testHours = changeHours * TEST_SHARE + TEST_BASE_HOURS * scale + TEST_HOURS_PER_MODULE * Math.max(1, modulesWithCode);
        }
        planWaves();
    }

    /** Topological order of modules by their dependencies inside the repository: libraries first. */
    private void planWaves() {
        Map<String, Module> byName = new HashMap<>();
        for (Module m : modules) {
            if (!m.packaging.equals("pom")) {
                byName.put(m.name(), m);
            }
        }
        Map<String, Integer> wave = new HashMap<>();
        for (String n : byName.keySet()) {
            depth(n, byName, wave, new LinkedHashSet<>());
        }
        int max = 0;
        for (int w : wave.values()) {
            max = Math.max(max, w);
        }
        for (int w = 0; w <= max && !wave.isEmpty(); w++) {
            List<String> names = new ArrayList<>();
            for (Module m : modules) {
                Integer mw = wave.get(m.name());
                if (mw != null && mw == w && !names.contains(m.name())) {
                    names.add(m.name());
                }
            }
            if (!names.isEmpty()) {
                waves.add(names);
            }
        }
    }

    private static int depth(String name, Map<String, Module> byName, Map<String, Integer> wave, Set<String> visiting) {
        Integer known = wave.get(name);
        if (known != null) {
            return known;
        }
        if (!visiting.add(name)) {
            return 0; // cycle: should not happen in a valid build; treat as no dependency
        }
        int d = 0;
        Module m = byName.get(name);
        for (String dep : m.internalDeps) {
            if (byName.containsKey(dep)) {
                d = Math.max(d, depth(dep, byName, wave, visiting) + 1);
            }
        }
        visiting.remove(name);
        wave.put(name, d);
        return d;
    }
}
