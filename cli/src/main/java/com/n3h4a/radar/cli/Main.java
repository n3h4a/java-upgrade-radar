package com.n3h4a.radar.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.n3h4a.radar.Analyzer;
import com.n3h4a.radar.Assessment;
import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;
import com.n3h4a.radar.report.MarkdownReport;
import com.n3h4a.radar.report.RadarJson;
import com.n3h4a.radar.report.Sarif;
import com.n3h4a.radar.report.TextReport;
import com.n3h4a.radar.rules.Catalog;
import com.n3h4a.radar.rules.Rule;

/**
 * Command line.
 *
 * <pre>
 * java-upgrade-radar [options] &lt;project dir or .zip&gt;
 * java-upgrade-radar compare --changed &lt;files.txt&gt; [--up-to PHASE] [--target-java n] &lt;project dir&gt;
 * java-upgrade-radar rules [--format text|markdown]
 * </pre>
 *
 * Exit code 0 normally, 1 when a finding reaches {@code --fail-on}, 2 on a usage or file error.
 */
public final class Main {

    public static final String VERSION = "0.1.0";
    static final long MAX_FILE_BYTES = 2_000_000;

    private static final String USAGE = """
            Usage:
              java-upgrade-radar [options] <project directory or .zip>
              java-upgrade-radar compare --changed <files.txt> [--up-to PHASE] [--target-java n] <project directory>
              java-upgrade-radar rules [--format text|markdown]

            Reads a Java / Spring codebase (Maven or Gradle) and reports what has to change to move it
            to Java 17/21 and Spring Boot 3, how much work that is, and in what order to do it.
            Nothing is compiled or run, and nothing leaves your machine.

            Options:
              --target-java <17|21>                    Java version to move to (default: 21)
              --format <text|json|markdown|sarif>      Output format (default: text)
              --output <file>                          Write the report to a file instead of stdout
              --fail-on <blocker|required|advised|none> Exit 1 if a finding is at least this severe (default: none)
              --examples <n>                           Locations listed per rule in text/markdown (default: 3)
              --all                                    List every location
              --version                                Print the version and exit
              --help                                   Print this help and exit

            compare: checks the radar against a real migration. <files.txt> lists the files that the
            migration changed (for example: git diff --name-only <before> <after>); the radar runs on the
            'before' checkout and reports file-level precision and recall.
              --up-to <PHASE>   Only count findings up to this phase: JAVA_17, BOOT_2_7, BOOT_3, JAVA_21, CLEANUP
                                (default: BOOT_3)
              --list            Also print the missed and the extra files
            """;

    private Main() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        try {
            if (args.length > 0 && args[0].equals("compare")) {
                return compare(args, out, err);
            }
            if (args.length > 0 && args[0].equals("rules")) {
                return rules(args, out, err);
            }
            return assess(args, out, err);
        } catch (UsageException ex) {
            err.println("java-upgrade-radar: " + ex.getMessage());
            err.println("Try --help.");
            return 2;
        } catch (IOException ex) {
            err.println("java-upgrade-radar: " + ex.getMessage());
            return 2;
        }
    }

    // ------------------------------------------------------------------------------------------------

    private static int assess(String[] args, PrintStream out, PrintStream err) throws IOException {
        int target = 21;
        String format = "text";
        String output = null;
        String failOn = "none";
        int examples = 3;
        String input = null;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--help", "-h" -> {
                    out.print(USAGE);
                    return 0;
                }
                case "--version" -> {
                    out.println("java-upgrade-radar " + VERSION);
                    return 0;
                }
                case "--target-java" -> target = targetJava(value(args, ++i, a));
                case "--format" -> format = choice(value(args, ++i, a), a, "text", "json", "markdown", "sarif");
                case "--output", "-o" -> output = value(args, ++i, a);
                case "--fail-on" -> failOn = choice(value(args, ++i, a), a, "blocker", "required", "advised", "none");
                case "--examples" -> examples = number(value(args, ++i, a), a);
                case "--all" -> examples = -1;
                default -> {
                    if (a.startsWith("-")) {
                        throw new UsageException("unknown option " + a);
                    }
                    if (input != null) {
                        throw new UsageException("give one project directory or zip");
                    }
                    input = a;
                }
            }
        }
        if (input == null) {
            out.print(USAGE);
            return 2;
        }
        Path path = Path.of(input);
        Map<String, String> files = load(path);
        if (files.isEmpty()) {
            throw new IOException("no Java, Maven or Gradle files found in " + input);
        }
        Assessment a = Analyzer.analyze(files, target);
        String title = path.toAbsolutePath().normalize().getFileName() == null ? input
                : path.toAbsolutePath().normalize().getFileName().toString();
        String report = switch (format) {
            case "json" -> RadarJson.render(a, VERSION);
            case "markdown" -> MarkdownReport.render(a, title, examples);
            case "sarif" -> Sarif.render(a, VERSION);
            default -> TextReport.render(a, title, examples);
        };
        if (output != null) {
            Files.writeString(Path.of(output), report, StandardCharsets.UTF_8);
            err.println("Wrote " + output + " (" + a.findings.size() + " findings, " + a.size().toLowerCase(Locale.ROOT)
                    + " upgrade)");
        } else {
            out.print(report);
        }
        return failed(a, failOn) ? 1 : 0;
    }

    static boolean failed(Assessment a, String failOn) {
        if (failOn.equals("none")) {
            return false;
        }
        Severity limit = Severity.valueOf(failOn.toUpperCase(Locale.ROOT));
        for (Finding f : a.findings) {
            if (f.severity.compareTo(limit) <= 0) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------

    private static int compare(String[] args, PrintStream out, PrintStream err) throws IOException {
        int target = 17;
        Phase upTo = Phase.BOOT_3;
        String changed = null;
        String input = null;
        boolean list = false;
        for (int i = 1; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--changed" -> changed = value(args, ++i, a);
                case "--target-java" -> target = targetJava(value(args, ++i, a));
                case "--up-to" -> {
                    String v = value(args, ++i, a).toUpperCase(Locale.ROOT);
                    try {
                        upTo = Phase.valueOf(v);
                    } catch (IllegalArgumentException ex) {
                        throw new UsageException("--up-to must be one of JAVA_17, BOOT_2_7, BOOT_3, JAVA_21, CLEANUP");
                    }
                }
                case "--list" -> list = true;
                default -> {
                    if (a.startsWith("-")) {
                        throw new UsageException("unknown option " + a);
                    }
                    input = a;
                }
            }
        }
        if (changed == null || input == null) {
            throw new UsageException("compare needs --changed <files.txt> and a project directory");
        }
        Set<String> actual = new TreeSet<>();
        for (String l : Files.readAllLines(Path.of(changed), StandardCharsets.UTF_8)) {
            String p = l.trim().replace('\\', '/');
            if (!p.isEmpty() && Analyzer.wanted(p)) {
                actual.add(p);
            }
        }
        Assessment a = Analyzer.analyze(load(Path.of(input)), target);
        Set<String> predicted = new TreeSet<>(a.filesToChange(upTo));
        Set<String> hit = new TreeSet<>(predicted);
        hit.retainAll(actual);
        out.println("predicted " + predicted.size() + "  actual " + actual.size() + "  correct " + hit.size()
                + "  precision " + percent(hit.size(), predicted.size()) + "  recall " + percent(hit.size(), actual.size()));
        if (list) {
            for (String p : actual) {
                if (!predicted.contains(p)) {
                    out.println("missed  " + p);
                }
            }
            for (String p : predicted) {
                if (!actual.contains(p)) {
                    out.println("extra   " + p + "  (" + reason(a, p) + ")");
                }
            }
        }
        return 0;
    }

    static String reason(Assessment a, String file) {
        for (Finding f : a.findings) {
            if (file.equals(f.file) && f.severity != Severity.ADVISED) {
                return f.rule.id + (f.line > 0 ? " line " + f.line : "");
            }
        }
        return "?";
    }

    static String percent(int part, int whole) {
        if (whole == 0) {
            return "n/a";
        }
        long tenths = Math.round(part * 1000.0 / whole);
        return (tenths / 10) + "." + (tenths % 10) + "%";
    }

    // ------------------------------------------------------------------------------------------------

    private static int rules(String[] args, PrintStream out, PrintStream err) {
        String format = "text";
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--format")) {
                format = choice(value(args, ++i, "--format"), "--format", "text", "markdown");
            } else {
                throw new UsageException("unknown option " + args[i]);
            }
        }
        StringBuilder b = new StringBuilder();
        if (format.equals("markdown")) {
            b.append("| Rule | Phase | Severity | What | Why | Fix | OpenRewrite |\n|---|---|---|---|---|---|---|\n");
            for (Rule r : Catalog.all()) {
                b.append("| `").append(r.id).append("` | ").append(r.phase.name()).append(" | ").append(r.severity.label)
                        .append(" | ").append(md(r.title)).append(" | ").append(md(r.why)).append(" | ").append(md(r.fix))
                        .append(" | ").append(r.recipe == null ? "" : "`" + r.recipe.substring(r.recipe.lastIndexOf('.') + 1) + "`")
                        .append(" |\n");
            }
        } else {
            for (Rule r : Catalog.all()) {
                b.append(r.id).append("  [").append(r.severity.name()).append(", ").append(r.phase.name()).append("]  ")
                        .append(r.title).append('\n');
            }
            b.append(Catalog.all().size()).append(" rules\n");
        }
        out.print(b);
        return 0;
    }

    private static String md(String s) {
        return s == null ? "" : s.replace("|", "\\|");
    }

    // ------------------------------------------------------------------------------------------------

    /** Reads the files the analysis needs from a directory or a zip, as paths relative to the project root. */
    static Map<String, String> load(Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IOException("no such file or directory: " + path);
        }
        Map<String, String> files = new TreeMap<>();
        if (Files.isDirectory(path)) {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    String name = dir.getFileName() == null ? "" : dir.getFileName().toString();
                    boolean skip = !dir.equals(path) && (name.equals(".git") || name.equals("node_modules")
                            || name.equals(".gradle") || name.equals(".idea") || name.equals("target"));
                    return skip ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    String rel = path.relativize(file).toString().replace('\\', '/');
                    if (attrs.isRegularFile() && attrs.size() <= MAX_FILE_BYTES && Analyzer.wanted(rel)) {
                        files.put(rel, read(Files.readAllBytes(file)));
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } else if (path.toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            try (InputStream in = Files.newInputStream(path); ZipInputStream zip = new ZipInputStream(in)) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    if (!e.isDirectory() && Analyzer.wanted(e.getName())) {
                        byte[] bytes = zip.readNBytes((int) MAX_FILE_BYTES + 1);
                        if (bytes.length <= MAX_FILE_BYTES) {
                            files.put(e.getName().replace('\\', '/'), read(bytes));
                        }
                    }
                }
            }
            return stripCommonRoot(files);
        } else {
            throw new IOException(path + " is not a directory or a .zip");
        }
        return files;
    }

    /** GitHub's "Download ZIP" puts everything under "repo-main/"; analyse from inside that folder. */
    static Map<String, String> stripCommonRoot(Map<String, String> files) {
        String root = null;
        for (String p : files.keySet()) {
            int slash = p.indexOf('/');
            String first = slash < 0 ? "" : p.substring(0, slash + 1);
            if (root == null) {
                root = first;
            } else if (!root.equals(first)) {
                return files;
            }
        }
        if (root == null || root.isEmpty() || hasBuildAtTop(files)) {
            return files;
        }
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, String> e : files.entrySet()) {
            out.put(e.getKey().substring(root.length()), e.getValue());
        }
        return out;
    }

    private static boolean hasBuildAtTop(Map<String, String> files) {
        return files.containsKey("pom.xml") || files.containsKey("build.gradle") || files.containsKey("build.gradle.kts");
    }

    static String read(byte[] bytes) {
        String s = new String(bytes, StandardCharsets.UTF_8);
        return s.startsWith("﻿") ? s.substring(1) : s;
    }

    // ------------------------------------------------------------------------------------------------

    private static String value(String[] args, int i, String option) {
        if (i >= args.length) {
            throw new UsageException(option + " needs a value");
        }
        return args[i];
    }

    private static int number(String v, String option) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException ex) {
            throw new UsageException(option + " needs a number, not " + v);
        }
    }

    private static int targetJava(String v) {
        int n = number(v, "--target-java");
        if (n != 17 && n != 21) {
            throw new UsageException("--target-java must be 17 or 21");
        }
        return n;
    }

    private static String choice(String v, String option, String... allowed) {
        String lower = v.toLowerCase(Locale.ROOT);
        for (String a : allowed) {
            if (a.equals(lower)) {
                return a;
            }
        }
        throw new UsageException(option + " must be one of " + String.join(", ", allowed));
    }

    static final class UsageException extends RuntimeException {
        UsageException(String message) {
            super(message);
        }
    }
}
