package com.n3h4a.radar.rules;

import java.util.ArrayList;
import java.util.List;

import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;

/** Files that are not code but still pin the old platform: spring.factories, container images, CI, JVM options. */
public final class FileChecks {

    /** {flag, why} - options the JVM refuses to start with on Java 17. */
    static final String[][] REMOVED_JVM_FLAGS = {
        {"UseConcMarkSweepGC", "CMS was removed in Java 14"},
        {"UseParNewGC", "ParNew was removed in Java 10"},
        {"CMSInitiatingOccupancyFraction", "CMS was removed in Java 14"},
        {"UseCMSInitiatingOccupancyOnly", "CMS was removed in Java 14"},
        {"CMSClassUnloadingEnabled", "CMS was removed in Java 14"},
        {"CMSParallelRemarkEnabled", "CMS was removed in Java 14"},
        {"CMSScavengeBeforeRemark", "CMS was removed in Java 14"},
        {"AggressiveOpts", "removed in Java 12"},
        {"PrintGCDateStamps", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"PrintGCTimeStamps", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"PrintGCApplicationStoppedTime", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"PrintGCApplicationConcurrentTime", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"PrintTenuringDistribution", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"PrintHeapAtGC", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"UseGCLogFileRotation", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"NumberOfGCLogFiles", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"GCLogFileSize", "old GC logging was replaced by -Xlog:gc* in Java 9"},
        {"UseSplitVerifier", "removed in Java 8"},
        {"UseFastAccessorMethods", "removed in Java 9"},
    };

    private FileChecks() {
    }

    public static boolean isDockerfile(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.equals("Dockerfile") || name.startsWith("Dockerfile.") || name.endsWith(".Dockerfile")
                || name.endsWith(".dockerfile") || name.equals("Containerfile");
    }

    public static boolean isCi(String path) {
        String p = path.toLowerCase();
        return (p.startsWith(".github/workflows/") && (p.endsWith(".yml") || p.endsWith(".yaml")))
                || p.equals(".travis.yml") || p.equals(".gitlab-ci.yml") || p.equals(".circleci/config.yml")
                || p.endsWith("jenkinsfile") || p.equals("azure-pipelines.yml") || p.equals("bitbucket-pipelines.yml")
                || p.equals("appveyor.yml") || p.equals(".appveyor.yml") || p.equals("cloudbuild.yaml")
                || p.equals("cloudbuild.yml") || p.equals("buildspec.yml");
    }

    /** Files where JVM options usually live. */
    public static boolean mayHoldJvmFlags(String path) {
        String p = path.toLowerCase();
        String name = p.substring(p.lastIndexOf('/') + 1);
        return isDockerfile(path) || name.endsWith(".sh") || name.endsWith(".bat") || name.endsWith(".cmd")
                || name.equals("jvm.config") || name.equals("gradle.properties") || name.equals("procfile")
                || name.endsWith(".conf") || name.endsWith(".env") || name.equals("makefile") || name.equals("pom.xml")
                || name.endsWith(".gradle") || name.endsWith(".gradle.kts") || name.startsWith("docker-compose")
                || name.endsWith(".service") || (name.endsWith(".yml") || name.endsWith(".yaml"))
                && (p.contains("k8s") || p.contains("kube") || p.contains("helm") || p.contains("deploy")
                        || p.contains("manifest") || name.startsWith("docker-compose"));
    }

    public static void springFactories(String path, String text, String module, List<Finding> out) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().startsWith("org.springframework.boot.autoconfigure.EnableAutoConfiguration")) {
                int classes = 0;
                for (int j = i; j < lines.length; j++) {
                    String l = lines[j].trim();
                    for (String part : l.split(",")) {
                        if (part.contains(".") && !part.contains("EnableAutoConfiguration")) {
                            classes++;
                        }
                    }
                    if (!l.endsWith("\\")) {
                        break;
                    }
                }
                out.add(new Finding(Catalog.BOOT_AUTOCONFIG, path, i + 1, lines[i].trim(),
                        Math.max(classes, 1) + " auto-configuration class(es) to move to AutoConfiguration.imports",
                        module));
            }
        }
    }

    public static void dockerfile(String path, String text, Context ctx, List<Finding> out) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].trim();
            if (!l.regionMatches(true, 0, "FROM ", 0, 5)) {
                continue;
            }
            String image = l.substring(5).trim();
            if (image.startsWith("--")) {
                int sp = image.indexOf(' ');
                image = sp < 0 ? "" : image.substring(sp + 1).trim();
            }
            int as = image.toLowerCase().indexOf(" as ");
            if (as > 0) {
                image = image.substring(0, as);
            }
            image(path, i + 1, l, image, ctx, out);
        }
    }

    public static void ci(String path, String text, Context ctx, List<Finding> out) {
        String[] lines = text.split("\n", -1);
        boolean inJdkList = false;
        int jdkIndent = 0;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String l = raw.trim();
            if (l.startsWith("#") || l.startsWith("//")) {
                continue;
            }
            int indent = raw.length() - raw.replace("\t", "  ").trim().length();
            if (inJdkList) {
                if (l.startsWith("- ") && indent >= jdkIndent) {
                    report(path, i + 1, l, javaIn(l.substring(2)), ctx, out);
                    continue;
                }
                if (!l.isEmpty()) {
                    inJdkList = false;
                }
            }
            String lower = l.toLowerCase();
            int colon = l.indexOf(':');
            String key = colon > 0 ? lower.substring(0, colon).trim() : "";
            String value = colon > 0 ? l.substring(colon + 1).trim() : "";
            if (key.equals("jdk") || key.equals("java") || key.equals("java-version") || key.equals("java_version")
                    || key.equals("jdkversionoption") || key.equals("jdk-version") || key.equals("javaversion")
                    || key.endsWith("java-version") || key.equals("- java-version")) {
                if (value.isEmpty()) {
                    inJdkList = true;
                    jdkIndent = indent;
                } else {
                    report(path, i + 1, l, javaIn(value), ctx, out);
                }
            } else if (key.equals("image") || key.equals("- image") || key.equals("container")) {
                image(path, i + 1, l, value, ctx, out);
            } else if (lower.startsWith("jdk ") || lower.startsWith("jdk(") || lower.contains("tool name: 'jdk")
                    || lower.contains("tool(name: 'jdk")) {
                report(path, i + 1, l, javaIn(l.substring(3)), ctx, out);
            }
        }
    }

    public static void jvmFlags(String path, String text, String module, List<Finding> out) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (l.indexOf("XX:") < 0) {
                continue;
            }
            for (String[] f : REMOVED_JVM_FLAGS) {
                if (l.contains("XX:+" + f[0]) || l.contains("XX:-" + f[0]) || l.contains("XX:" + f[0] + "=")) {
                    out.add(new Finding(Catalog.RUN_JVM_FLAGS, path, i + 1, l.trim(), "-XX:" + f[0] + ": " + f[1], module));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------

    private static void image(String path, int line, String evidence, String image, Context ctx, List<Finding> out) {
        if (!javaImage(image)) {
            return;
        }
        int v = javaIn(image);
        if (v > 0 && v < 17) {
            out.add(new Finding(Catalog.RUN_IMAGE, Phase.JAVA_17, Severity.REQUIRED, path, line, evidence,
                    "image " + image + " is Java " + v, null));
        } else if (v >= 17 && v < 21 && ctx.targetJava >= 21) {
            out.add(new Finding(Catalog.RUN_IMAGE, Phase.JAVA_21, Severity.REQUIRED, path, line, evidence,
                    "image " + image + " is Java " + v, null));
        }
    }

    private static void report(String path, int line, String evidence, int v, Context ctx, List<Finding> out) {
        if (v > 0 && v < 17) {
            out.add(new Finding(Catalog.RUN_CI, Phase.JAVA_17, Severity.REQUIRED, path, line, evidence,
                    "pipeline uses Java " + v, null));
        } else if (v >= 17 && v < 21 && ctx.targetJava >= 21) {
            out.add(new Finding(Catalog.RUN_CI, Phase.JAVA_21, Severity.REQUIRED, path, line, evidence,
                    "pipeline uses Java " + v, null));
        }
    }

    static boolean javaImage(String image) {
        String i = image.toLowerCase();
        for (String k : new String[] {"openjdk", "jdk", "jre", "java", "temurin", "corretto", "zulu", "liberica",
            "sapmachine", "semeru", "maven", "gradle", "graalvm", "dragonwell"}) {
            if (i.contains(k)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The oldest Java version written in an image name, CI value or list ("8", "1.8", "openjdk11", "jdk-11",
     * "maven:3.8.6-openjdk-11", "[ 8, 11 ]"), or -1. Numbers that cannot be Java versions (3.8.6, alpine 3.18)
     * are ignored.
     */
    static int javaIn(String text) {
        List<String> words = new ArrayList<>();
        StringBuilder w = new StringBuilder();
        String t = text.toLowerCase();
        for (int i = 0; i <= t.length(); i++) {
            char c = i < t.length() ? t.charAt(i) : ' ';
            if (Character.isLetterOrDigit(c) || c == '.') {
                w.append(c);
            } else {
                if (w.length() > 0) {
                    words.add(w.toString());
                }
                w.setLength(0);
            }
        }
        int oldest = -1;
        String prev = "";
        for (String word : words) {
            int v = javaWord(word, prev);
            if (v > 0 && (oldest < 0 || v < oldest)) {
                oldest = v;
            }
            prev = word;
        }
        return oldest;
    }

    private static int javaWord(String word, String prev) {
        String digits = word;
        for (String p : new String[] {"adoptopenjdk", "openjdk", "temurin", "corretto", "jdk", "jre", "java", "zulu"}) {
            if (digits.startsWith(p) && digits.length() > p.length() && Character.isDigit(digits.charAt(p.length()))) {
                digits = digits.substring(p.length());
                break;
            }
        }
        if (digits.startsWith("1.8")) {
            return 8;
        }
        if (digits.isEmpty() || !Character.isDigit(digits.charAt(0))) {
            return -1;
        }
        int n = 0;
        int k = 0;
        while (k < digits.length() && Character.isDigit(digits.charAt(k))) {
            n = n * 10 + (digits.charAt(k) - '0');
            k++;
            if (n > 1000) {
                return -1;
            }
        }
        String rest = digits.substring(k);
        if (rest.startsWith("u")) {
            return n == 8 ? 8 : -1; // 8u302
        }
        // version numbers of other tools (maven 3.8.6, alpine 3.18, node 20) are not Java versions
        boolean plain = rest.isEmpty() || rest.startsWith(".0") || rest.startsWith("-");
        boolean javaish = n == 8 || n == 11 || n == 17 || n == 21 || n == 25 || (n >= 9 && n <= 24 && !prev.equals("alpine")
                && !prev.equals("node") && !prev.equals("ubuntu") && !prev.equals("debian") && !prev.equals("bookworm"));
        if (!plain || !javaish) {
            return -1;
        }
        if (prev.equals("alpine") || prev.equals("node") || prev.equals("python") || prev.equals("ubuntu")
                || prev.equals("debian") || prev.equals("bullseye") || prev.equals("windowsservercore")) {
            return -1;
        }
        return n;
    }
}
