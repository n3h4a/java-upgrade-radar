package com.n3h4a.radar.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.n3h4a.radar.Analyzer;
import com.n3h4a.radar.report.RadarJson;

/**
 * Writes inputs and the Java results for them, so scripts/check-js-parity.mjs can prove the browser build
 * produces the same report byte for byte. Usage: ParityFixtures &lt;out.json&gt; &lt;project dir&gt;...
 */
public final class ParityFixtures {

    private ParityFixtures() {
    }

    public static void main(String[] args) throws IOException {
        List<String> entries = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            Path root = Path.of(args[i]);
            String packed = pack(load(root));
            for (int target : new int[] {17, 21}) {
                entries.add("{\"name\": " + RadarJson.str(root.getFileName() + " to Java " + target) + ", \"target\": " + target
                        + ", \"packed\": " + RadarJson.str(packed) + ", \"json\": "
                        + RadarJson.str(WebMain.analyze(packed, target)) + "}");
            }
        }
        String gradle = pack(Map.of(
                "settings.gradle.kts", "include(\"api\")\n",
                "build.gradle.kts", "plugins {\n    id(\"org.springframework.boot\") version \"2.6.1\" apply false\n}\n",
                "api/build.gradle.kts", "java { sourceCompatibility = JavaVersion.VERSION_11 }\n"
                        + "dependencies {\n    implementation(\"org.springframework.cloud:spring-cloud-starter-sleuth\")\n}\n",
                "api/src/main/kotlin/a/Api.kt", "package a\nimport javax.validation.Valid\nclass Api\n"));
        entries.add("{\"name\": \"kotlin gradle\", \"target\": 21, \"packed\": " + RadarJson.str(gradle) + ", \"json\": "
                + RadarJson.str(WebMain.analyze(gradle, 21)) + "}");
        Files.writeString(Path.of(args[0]), "[\n" + String.join(",\n", entries) + "\n]\n", StandardCharsets.UTF_8);
    }

    static Map<String, String> load(Path root) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                String rel = root.relativize(p).toString().replace('\\', '/');
                if (Files.isRegularFile(p) && Analyzer.wanted(rel)) {
                    files.put(rel, Files.readString(p, StandardCharsets.UTF_8));
                }
            }
        }
        return files;
    }

    static String pack(Map<String, String> files) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : new TreeMap<>(files).entrySet()) {
            b.append(e.getKey()).append('\0').append(e.getValue()).append('\0');
        }
        return b.toString();
    }
}
