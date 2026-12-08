package com.n3h4a.radar;

import static com.n3h4a.radar.Fixtures.count;
import static com.n3h4a.radar.Fixtures.example;
import static com.n3h4a.radar.Fixtures.has;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;
import com.n3h4a.radar.report.MarkdownReport;
import com.n3h4a.radar.report.RadarJson;
import com.n3h4a.radar.report.Sarif;
import com.n3h4a.radar.report.TextReport;

/** The whole analysis on examples/legacy-shop, a Spring Boot 2.3 / Java 8 multi-module app. */
class AnalyzerTest {

    static final Map<String, String> SHOP = example("legacy-shop");

    @Test
    void readsTheProject() {
        Assessment a = Analyzer.analyze(SHOP, 21);
        assertEquals(8, a.currentJava);
        assertEquals("2.3.12.RELEASE", a.currentBoot);
        assertEquals("Hoxton.SR12", a.currentSpringCloud);
        assertEquals(4, a.modules.size());
        assertTrue(a.problems.isEmpty(), a.problems.toString());
        assertEquals(List.of(List.of("shop-common"), List.of("orders-api", "reporting-batch")), a.waves);
    }

    @Test
    void findsWhatAReviewerWould() {
        Assessment a = Analyzer.analyze(SHOP, 21);
        for (String rule : new String[] {"JDK-NASHORN", "JDK-REMOVED-API", "JDK-REMOVED-JAVA-EE", "BUILD-LOMBOK",
            "BUILD-JACOCO", "RUN-IMAGE", "RUN-CI", "RUN-JVM-FLAGS", "BOOT-TO-2.7", "BOOT-TO-3", "BOOT-JAKARTA",
            "BOOT-JAKARTA-DEPS", "BOOT-PROPERTIES-2X", "BOOT-PROPERTIES-3", "BOOT-AUTOCONFIG-REGISTRATION",
            "SEC-WEB-SECURITY-ADAPTER", "SEC-REQUEST-MATCHERS", "HIB-TYPE-ANNOTATIONS", "HIB-LEGACY-CRITERIA",
            "HIB-DEPENDENCIES", "CLOUD-REMOVED", "CLOUD-RELEASE-TRAIN", "API-SPRINGFOX", "API-SWAGGER2-ANNOTATIONS",
            "SF-HTTP-STATUS-CODE", "DATA-PAGING-REPOSITORY", "DATA-ELASTICSEARCH-CLIENT", "BATCH-5", "TEST-JUNIT4",
            "TEST-MOCKITO-REMOVED", "JDK-BOXED-CONSTRUCTORS", "JDK-FINALIZE"}) {
            assertTrue(has(a, rule), rule);
        }
        assertEquals(4, count(a, "BOOT-TO-2.7"), "2.3 -> 2.4 -> 2.5 -> 2.6 -> 2.7");
        assertEquals(1, count(a, "CLOUD-RELEASE-TRAIN", "pom.xml"));
    }

    @Test
    void everyFindingPointsAtARealLine() {
        Assessment a = Analyzer.analyze(SHOP, 21);
        for (Finding f : a.findings) {
            if (f.file == null || com.n3h4a.radar.scan.ConfigFile.isConfig(f.file)) {
                continue; // config findings show the flattened key (spring.redis.host), not the YAML line
            }
            String text = SHOP.get(f.file);
            assertTrue(text != null, "unknown file " + f.file);
            if (f.line > 0 && f.evidence != null && !f.evidence.isEmpty() && !f.evidence.startsWith("<")) {
                String line = text.split("\n", -1)[f.line - 1].trim();
                assertTrue(line.startsWith(f.evidence.length() > 20 ? f.evidence.substring(0, 20) : f.evidence),
                        f.rule.id + " " + f.file + ":" + f.line + " says '" + f.evidence + "' but the line is '" + line + "'");
            }
        }
    }

    @Test
    void phasesAndSeveritiesFollowTheCatalogue() {
        Assessment a = Analyzer.analyze(SHOP, 21);
        for (Finding f : a.findings) {
            assertTrue(f.phase != Phase.JAVA_21 || a.targetJava == 21);
        }
        Assessment to17 = Analyzer.analyze(SHOP, 17);
        assertFalse(to17.findings.stream().anyMatch(f -> f.phase == Phase.JAVA_21));
        assertTrue(to17.totalHours() < a.totalHours());
    }

    @Test
    void effortIsARangeAndRecipesOnlyLowerIt() {
        Assessment a = Analyzer.analyze(SHOP, 21);
        assertTrue(a.changeHours > 0 && a.testHours > 0);
        assertTrue(a.changeHoursAutomated <= a.changeHours);
        assertTrue(a.lowDays() < a.highDays());
        double sum = 0;
        for (Assessment.RuleSummary s : a.summaries) {
            if (s.severity != Severity.ADVISED) {
                sum += s.hours;
            }
        }
        assertEquals(a.changeHours, sum, 1e-9);
        assertEquals(0.25, Assessment.sizeFactor(100));
        assertEquals(1.0, Assessment.sizeFactor(20000), 1e-9);
        assertEquals(3.0, Assessment.sizeFactor(5_000_000));
    }

    @Test
    void filesToChangeLeaveOutAdvice() {
        Assessment a = Analyzer.analyze(SHOP, 17);
        Set<String> files = a.filesToChange(Phase.BOOT_3);
        assertTrue(files.contains("orders-api/src/main/java/com/example/shop/orders/security/SecurityConfig.java"));
        assertTrue(files.contains("Dockerfile"));
        assertFalse(files.contains("common/pom.xml") && a.findings.stream()
                .filter(f -> "common/pom.xml".equals(f.file)).allMatch(f -> f.severity == Severity.ADVISED));
    }

    @Test
    void reportsRender() {
        Assessment a = Analyzer.analyze(SHOP, 21);
        String json = RadarJson.render(a, "test");
        assertTrue(json.startsWith("{") && json.trim().endsWith("}"));
        assertTrue(json.contains("\"springBoot\": \"2.3.12.RELEASE\""));
        new Json(json).validate();
        new Json(Sarif.render(a, "test")).validate();
        String text = TextReport.render(a, "legacy-shop", 2);
        assertTrue(text.contains("Spring Boot 3 and Jakarta EE"));
        assertTrue(text.chars().allMatch(c -> c < 128), "text report is ASCII");
        assertTrue(MarkdownReport.render(a, "legacy-shop", 2).contains("| Blocker | **SEC-WEB-SECURITY-ADAPTER**"));
        String sarif = Sarif.render(a, "test");
        assertTrue(sarif.contains("\"ruleId\": \"BOOT-JAKARTA\""));
        assertTrue(sarif.contains("\"level\": \"error\""));
    }

    @Test
    void emptyAndModernProjects() {
        Assessment empty = Analyzer.analyze(Map.of("README.md", "hi"), 21);
        assertTrue(empty.findings.isEmpty());
        assertEquals(0, empty.totalHours());
        Assessment modern = Analyzer.analyze(Map.of("pom.xml", Fixtures.bootPom("3.3.0", "21", ""),
                "src/main/java/a/A.java", "package a;\nimport jakarta.persistence.Entity;\nclass A {}\n"), 21);
        assertTrue(modern.findings.isEmpty(), modern.findings.toString());
    }
}
