package com.n3h4a.radar.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

    static final String SHOP = Path.of("..", "examples", "legacy-shop").toString();

    record Run(int code, String out, String err) {
    }

    static Run run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Main.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void textReport() {
        Run r = run(SHOP);
        assertEquals(0, r.code);
        assertTrue(r.out.contains("Spring Boot 2.3.12.RELEASE"), r.out);
        assertTrue(r.out.contains("Wave 1  shop-common"));
        assertTrue(r.out.contains("rewrite-maven-plugin"));
    }

    @Test
    void failOnGatesABuild() {
        assertEquals(1, run("--fail-on", "blocker", SHOP).code);
        assertEquals(0, run("--fail-on", "none", SHOP).code);
    }

    @Test
    void formatsAndOutputFile(@TempDir Path dir) throws IOException {
        assertTrue(run("--format", "json", SHOP).out.contains("\"tool\": \"java-upgrade-radar\""));
        assertTrue(run("--format", "markdown", SHOP).out.startsWith("# Upgrade assessment: legacy-shop"));
        assertTrue(run("--format", "sarif", SHOP).out.contains("\"version\": \"2.1.0\""));
        Path file = dir.resolve("report.json");
        Run r = run("--format", "json", "--output", file.toString(), SHOP);
        assertEquals(0, r.code);
        assertTrue(r.err.startsWith("Wrote "));
        assertTrue(Files.readString(file).contains("\"waves\""));
    }

    @Test
    void readsAGithubStyleZip(@TempDir Path dir) throws IOException {
        Path zip = dir.resolve("shop.zip");
        try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream z = new ZipOutputStream(os)) {
            Map<String, String> files = Map.of(
                    "shop-main/pom.xml", Files.readString(Path.of(SHOP, "pom.xml")),
                    "shop-main/common/pom.xml", Files.readString(Path.of(SHOP, "common", "pom.xml")),
                    "shop-main/README.md", "ignored");
            for (Map.Entry<String, String> e : files.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        Run r = run("--format", "json", zip.toString());
        assertEquals(0, r.code, r.err);
        assertTrue(r.out.contains("\"file\": \"pom.xml\""), "the shop-main/ folder is stripped");
    }

    @Test
    void compareAgainstAKnownChangeList(@TempDir Path dir) throws IOException {
        Path changed = dir.resolve("changed.txt");
        Files.writeString(changed, String.join("\n",
                "orders-api/src/main/java/com/example/shop/orders/security/SecurityConfig.java",
                "orders-api/src/main/java/com/example/shop/orders/web/OrderController.java",
                "docs/upgrade.md",
                "orders-api/src/main/java/com/example/shop/orders/NewThing.java"));
        Run r = run("compare", "--changed", changed.toString(), "--list", SHOP);
        assertEquals(0, r.code, r.err);
        assertTrue(r.out.startsWith("predicted "), r.out);
        assertTrue(r.out.contains("actual 3  correct 2"), "docs are not counted; the new file is a miss: " + r.out);
        assertTrue(r.out.contains("missed  orders-api/src/main/java/com/example/shop/orders/NewThing.java"));
        assertTrue(r.out.contains("extra   Dockerfile  (RUN-"), r.out);
    }

    @Test
    void rulesCatalogue() {
        Run r = run("rules");
        assertTrue(r.out.contains("BOOT-JAKARTA  [REQUIRED, BOOT_3]"));
        assertTrue(run("rules", "--format", "markdown").out.startsWith("| Rule | Phase |"));
    }

    @Test
    void usageErrors() {
        assertEquals(2, run().code);
        assertEquals(2, run("--target-java", "11", SHOP).code);
        assertEquals(2, run("--format", "pdf", SHOP).code);
        assertEquals(2, run("--bogus", SHOP).code);
        assertEquals(2, run("does/not/exist").code);
        assertEquals(2, run("compare", SHOP).code);
        assertEquals(0, run("--help").code);
        assertTrue(run("--version").out.startsWith("java-upgrade-radar " + Main.VERSION));
    }
}
