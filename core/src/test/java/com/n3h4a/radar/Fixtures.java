package com.n3h4a.radar;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.n3h4a.radar.model.Finding;

/** Helpers to build small projects in memory and to load the example project from disk. */
final class Fixtures {

    private Fixtures() {
    }

    /** Pairs of path and content. */
    static Map<String, String> project(String... pathsAndContents) {
        Map<String, String> m = new TreeMap<>();
        for (int i = 0; i + 1 < pathsAndContents.length; i += 2) {
            m.put(pathsAndContents[i], pathsAndContents[i + 1]);
        }
        return m;
    }

    static Map<String, String> example(String name) {
        Path root = Path.of("..", "examples", name);
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                String rel = root.relativize(p).toString().replace('\\', '/');
                if (Files.isRegularFile(p) && Analyzer.wanted(rel)) {
                    files.put(rel, Files.readString(p, StandardCharsets.UTF_8));
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return files;
    }

    static String bootPom(String bootVersion, String javaVersion, String dependencies) {
        return """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <parent>
                    <groupId>org.springframework.boot</groupId>
                    <artifactId>spring-boot-starter-parent</artifactId>
                    <version>%s</version>
                  </parent>
                  <groupId>com.acme</groupId>
                  <artifactId>app</artifactId>
                  <version>1.0</version>
                  <properties>
                    <java.version>%s</java.version>
                  </properties>
                  <dependencies>
                %s
                  </dependencies>
                </project>
                """.formatted(bootVersion, javaVersion, dependencies);
    }

    static String dep(String group, String artifact, String version) {
        return "    <dependency><groupId>" + group + "</groupId><artifactId>" + artifact + "</artifactId>"
                + (version == null ? "" : "<version>" + version + "</version>") + "</dependency>";
    }

    static boolean has(Assessment a, String ruleId) {
        return count(a, ruleId) > 0;
    }

    static long count(Assessment a, String ruleId) {
        return a.findings.stream().filter(f -> f.rule.id.equals(ruleId)).count();
    }

    static long count(Assessment a, String ruleId, String file) {
        return a.findings.stream().filter(f -> f.rule.id.equals(ruleId) && file.equals(f.file)).count();
    }

    static Finding first(Assessment a, String ruleId) {
        return a.findings.stream().filter(f -> f.rule.id.equals(ruleId)).findFirst().orElseThrow();
    }
}
