package com.n3h4a.radar.report;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.n3h4a.radar.Assessment;
import com.n3h4a.radar.model.Severity;

/** Small formatting helpers that also run in the browser build (no String.format there). */
public final class Fmt {

    private Fmt() {
    }

    /** One decimal place: 12.25 -> "12.3", 3.0 -> "3". */
    public static String one(double v) {
        long r = Math.round(v * 10);
        String sign = r < 0 ? "-" : "";
        r = Math.abs(r);
        return r % 10 == 0 ? sign + (r / 10) : sign + (r / 10) + "." + (r % 10);
    }

    /** Whole number, rounded. */
    public static String whole(double v) {
        return Long.toString(Math.round(v));
    }

    public static String pad(String s, int width) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < width) {
            b.append(' ');
        }
        return b.toString();
    }

    public static String padLeft(String s, int width) {
        StringBuilder b = new StringBuilder();
        while (b.length() + s.length() < width) {
            b.append(' ');
        }
        return b.append(s).toString();
    }

    public static String plural(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    /** "Java 8 / Spring Boot 2.3.4 / Spring Cloud Hoxton.SR8" as far as known. */
    public static String stack(Assessment a) {
        List<String> parts = new ArrayList<>();
        parts.add(a.currentJava <= 0 ? "Java (unknown)"
                : a.currentJavaHighest > a.currentJava ? "Java " + a.currentJava + "-" + a.currentJavaHighest
                : "Java " + a.currentJava);
        if (a.currentBoot != null) {
            parts.add("Spring Boot " + a.currentBoot);
        }
        if (a.currentSpringCloud != null) {
            parts.add("Spring Cloud " + a.currentSpringCloud);
        }
        return String.join(" / ", parts);
    }

    public static String target(Assessment a) {
        return "Java " + a.targetJava + (a.currentBoot != null ? " / Spring Boot 3" : "");
    }

    /** OpenRewrite recipes that cover part of the work found, in phase order. */
    public static List<String> recipes(Assessment a) {
        Set<String> out = new LinkedHashSet<>();
        for (Assessment.RuleSummary s : a.summaries) {
            if (s.rule.recipe != null && s.severity != Severity.ADVISED) {
                out.add(s.rule.recipe);
            }
        }
        return new ArrayList<>(out);
    }

    /** A ready-to-run Maven command for the recipes (rewrite-spring pulls in rewrite-migrate-java and testing). */
    public static String rewriteCommand(List<String> recipes) {
        return "mvn -U org.openrewrite.maven:rewrite-maven-plugin:run "
                + "-Drewrite.recipeArtifactCoordinates=org.openrewrite.recipe:rewrite-spring:RELEASE "
                + "-Drewrite.activeRecipes=" + String.join(",", recipes);
    }
}
