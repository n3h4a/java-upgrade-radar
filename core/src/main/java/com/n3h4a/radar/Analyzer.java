package com.n3h4a.radar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Version;
import com.n3h4a.radar.rules.BuildChecks;
import com.n3h4a.radar.rules.Catalog;
import com.n3h4a.radar.rules.ConfigChecks;
import com.n3h4a.radar.rules.Context;
import com.n3h4a.radar.rules.FileChecks;
import com.n3h4a.radar.rules.JavaChecks;
import com.n3h4a.radar.scan.ConfigFile;
import com.n3h4a.radar.scan.GradleReader;
import com.n3h4a.radar.scan.JavaSource;
import com.n3h4a.radar.scan.ParseException;
import com.n3h4a.radar.scan.PomReader;

/**
 * Assesses a repository: give it every file (path relative to the repository root, and text) and it returns
 * what has to change for Java 21 and Spring Boot 3, the effort, and the order to do it in.
 */
public final class Analyzer {

    private Analyzer() {
    }

    public static Assessment analyze(Map<String, String> input, int targetJava) {
        Map<String, String> files = new LinkedHashMap<>();
        List<String> paths = new ArrayList<>();
        for (Map.Entry<String, String> e : input.entrySet()) {
            String p = normalise(e.getKey());
            if (!ignored(p)) {
                files.put(p, e.getValue());
                paths.add(p);
            }
        }
        Collections.sort(paths);
        Assessment a = new Assessment(targetJava);

        // ---- build files
        Map<String, String> gradleProps = new HashMap<>();
        String gradleVersion = null;
        String wrapperFile = null;
        for (String p : paths) {
            String name = fileName(p);
            if (name.equals("gradle.properties") && !p.contains("/")) {
                gradleProps.putAll(GradleReader.properties(files.get(p)));
            }
            if (p.endsWith("gradle/wrapper/gradle-wrapper.properties")) {
                gradleVersion = GradleReader.wrapperVersion(files.get(p));
                wrapperFile = p;
            }
        }
        for (String p : paths) {
            String name = fileName(p);
            try {
                if (name.equals("pom.xml") && !p.contains("src/")) {
                    a.modules.add(PomReader.read(p, files.get(p)));
                } else if ((name.equals("build.gradle") || name.equals("build.gradle.kts")) && !p.contains("src/")) {
                    Module m = GradleReader.read(p, files.get(p), gradleProps);
                    m.gradleVersion = gradleVersion;
                    a.modules.add(m);
                }
            } catch (ParseException ex) {
                a.problems.add(p + ": " + ex.getMessage());
            }
        }
        // other Gradle scripts (apply from: 'dependencies.gradle', buildSrc convention plugins) add to their module
        for (String p : paths) {
            if (!extraGradleScript(p)) {
                continue;
            }
            Module owner = owner(a.modules, p);
            if (owner == null || owner.build != Module.Build.GRADLE) {
                continue;
            }
            try {
                Module extra = GradleReader.read(p, files.get(p), gradleProps);
                owner.dependencies.addAll(extra.dependencies);
                owner.plugins.addAll(extra.plugins);
                if (owner.bootVersion == null && extra.bootVersion != null) {
                    owner.bootVersion = extra.bootVersion;
                    owner.bootVersionFile = p;
                    owner.bootVersionLine = extra.bootVersionLine;
                }
            } catch (ParseException ex) {
                a.problems.add(p + ": " + ex.getMessage());
            }
        }
        resolveModules(a);

        // ---- project context
        Context ctx = new Context();
        ctx.targetJava = targetJava;
        for (Module m : a.modules) {
            if (m.artifactId != null && !m.artifactId.isEmpty()) {
                ctx.projectArtifacts.add(m.artifactId);
            }
            if (m.bootVersion != null || m.hasDependency("org.springframework.boot", "spring-boot")) {
                ctx.springBoot = true;
            }
            if (m.hasDependency("org.junit.vintage", "junit-vintage-engine")) {
                ctx.vintageEngine = true;
            }
            if (Version.known(m.bootVersion) && (ctx.bootVersion == null || Version.older(m.bootVersion, ctx.bootVersion))) {
                ctx.bootVersion = m.bootVersion;
            }
            if (m.javaVersion > 0 && (ctx.javaVersion < 0 || m.javaVersion < ctx.javaVersion)) {
                ctx.javaVersion = m.javaVersion;
            }
            if (m.javaVersion > a.currentJavaHighest) {
                a.currentJavaHighest = m.javaVersion;
            }
        }
        a.currentJava = ctx.javaVersion;
        a.currentBoot = ctx.bootVersion;
        for (Module m : a.modules) {
            if (m.springCloudVersion != null && a.currentSpringCloud == null) {
                a.currentSpringCloud = m.springCloudVersion;
            }
        }

        // ---- sources
        boolean controllers = false;
        for (String p : paths) {
            if (!isSource(p)) {
                continue;
            }
            Module m = owner(a.modules, p);
            Context fileCtx = forModule(ctx, m);
            JavaSource src = new JavaSource(p, files.get(p));
            a.sourceFiles++;
            if (src.isTest()) {
                a.testFiles++;
            }
            a.linesOfCode += src.lineCount();
            for (JavaSource.Token t : src.tokens) {
                if (t.kind == JavaSource.Kind.IDENT && (t.text.equals("PathVariable") || t.text.equals("RequestParam"))) {
                    ctx.usesSpringMvcParams = true;
                }
                if (t.kind == JavaSource.Kind.IDENT && (t.text.equals("RestController") || t.text.equals("Controller"))) {
                    controllers = true;
                }
            }
            a.findings.addAll(JavaChecks.check(src, fileCtx, m == null ? null : m.name()));
        }

        // ---- builds
        for (Module m : a.modules) {
            BuildChecks.check(m, forModule(ctx, m), files, a.findings);
        }
        if (wrapperFile != null) {
            BuildChecks.gradle(wrapperFile, files.get(wrapperFile), gradleVersion, ctx, a.findings);
        }

        // ---- other files
        boolean boot2 = ctx.springBoot && (!Version.known(ctx.bootVersion) || Version.major(ctx.bootVersion) < 3);
        for (String p : paths) {
            String text = files.get(p);
            Module m = owner(a.modules, p);
            String mod = m == null ? null : m.name();
            if (boot2 && ConfigFile.isConfig(p) && !p.contains("/test/")) {
                ConfigChecks.check(new ConfigFile(p, text), mod, a.findings);
            }
            if (boot2 && p.endsWith("META-INF/spring.factories")) {
                FileChecks.springFactories(p, text, mod, a.findings);
            }
            if (FileChecks.isDockerfile(p)) {
                FileChecks.dockerfile(p, text, ctx, a.findings);
            }
            if (FileChecks.isCi(p)) {
                FileChecks.ci(p, text, ctx, a.findings);
            }
            if (FileChecks.mayHoldJvmFlags(p)) {
                FileChecks.jvmFlags(p, text, mod, a.findings);
            }
        }
        if (boot2 && controllers) {
            a.findings.add(new Finding(Catalog.SF_TRAILING_SLASH, null, 0, "",
                    "The project has web controllers; check whether any client calls them with a trailing slash.", null));
        }
        a.finish();
        return a;
    }

    /** Parents, inherited versions and the module dependency graph. */
    private static void resolveModules(Assessment a) {
        Map<String, Module> byPath = new HashMap<>();
        Map<String, Module> byCoord = new HashMap<>();
        for (Module m : a.modules) {
            byPath.put(m.file, m);
            if (m.artifactId != null) {
                byCoord.put(m.groupId + ":" + m.artifactId, m);
                byCoord.put("*:" + m.artifactId, m);
            }
        }
        Module rootGradle = byPath.containsKey("build.gradle") ? byPath.get("build.gradle") : byPath.get("build.gradle.kts");
        // parents first: sort by depth of the parent chain
        Map<Module, List<Module>> chains = new HashMap<>();
        for (Module m : a.modules) {
            List<Module> chain = new ArrayList<>();
            Module cur = m;
            for (int guard = 0; guard < 10; guard++) {
                Module parent = parentOf(cur, byPath, byCoord, rootGradle);
                if (parent == null || parent == m || chain.contains(parent)) {
                    break;
                }
                chain.add(parent);
                cur = parent;
            }
            chains.put(m, chain);
        }
        List<Module> ordered = new ArrayList<>(a.modules);
        ordered.sort((x, y) -> chains.get(x).size() - chains.get(y).size());
        for (Module m : ordered) {
            List<Module> chain = chains.get(m);
            for (Module p : chain) {
                if (m.bootVersion == null && p.bootVersion != null) {
                    m.bootVersion = p.bootVersion;
                }
                if (m.springCloudVersion == null && p.springCloudVersion != null) {
                    m.springCloudVersion = p.springCloudVersion;
                }
            }
            if (m.build == Module.Build.MAVEN) {
                PomReader.resolve(m, chain);
            } else if (m.javaVersion < 0) {
                for (Module p : chain) {
                    if (p.javaVersion > 0) {
                        m.javaVersion = p.javaVersion;
                        break;
                    }
                }
            }
        }
        // internal dependencies (Maven: by coordinates; Gradle: project(':x') already read)
        for (Module m : a.modules) {
            if (m.build == Module.Build.MAVEN) {
                for (com.n3h4a.radar.model.Dep d : m.dependencies) {
                    Module target = byCoord.get(d.group + ":" + d.artifact);
                    if (target != null && target != m && !d.managed && !m.internalDeps.contains(target.name())) {
                        m.internalDeps.add(target.name());
                    }
                }
            }
        }
    }

    private static Module parentOf(Module m, Map<String, Module> byPath, Map<String, Module> byCoord, Module rootGradle) {
        if (m.build == Module.Build.GRADLE) {
            return m == rootGradle ? null : rootGradle;
        }
        if (m.parentArtifactId == null) {
            return null;
        }
        String rel = m.parentRelativePath == null || m.parentRelativePath.isEmpty() ? "../pom.xml" : m.parentRelativePath;
        if (!rel.endsWith(".xml")) {
            rel = rel + (rel.endsWith("/") ? "" : "/") + "pom.xml";
        }
        Module byRel = byPath.get(normalise(join(m.dir, rel)));
        if (byRel != null && m.parentArtifactId.equals(byRel.artifactId)) {
            return byRel;
        }
        Module c = byCoord.get(m.parentGroupId + ":" + m.parentArtifactId);
        return c != null ? c : byCoord.get("*:" + m.parentArtifactId);
    }

    static boolean extraGradleScript(String p) {
        String name = fileName(p);
        if (!(name.endsWith(".gradle") || name.endsWith(".gradle.kts")) || name.startsWith("build.gradle")
                || name.startsWith("settings.gradle") || name.startsWith("init.gradle")) {
            return false;
        }
        return !p.contains("src/") || p.startsWith("buildSrc/src/main/") || p.contains("/buildSrc/src/main/");
    }

    private static Context forModule(Context project, Module m) {
        Context c = new Context();
        c.targetJava = project.targetJava;
        c.springBoot = project.springBoot;
        c.vintageEngine = project.vintageEngine;
        c.usesSpringMvcParams = project.usesSpringMvcParams;
        c.projectArtifacts = project.projectArtifacts;
        c.javaVersion = m != null && m.javaVersion > 0 ? m.javaVersion : project.javaVersion;
        c.bootVersion = m != null && m.bootVersion != null ? m.bootVersion : project.bootVersion;
        return c;
    }

    /** The module whose directory is the longest prefix of the path. */
    static Module owner(List<Module> modules, String path) {
        Module best = null;
        for (Module m : modules) {
            boolean inside = m.dir.isEmpty() || path.startsWith(m.dir + "/");
            if (inside && (best == null || m.dir.length() > best.dir.length())) {
                best = m;
            }
        }
        return best;
    }

    /** True for the files the analysis reads; anything else can be left out when collecting a project. */
    public static boolean wanted(String path) {
        String p = normalise(path);
        if (p.isEmpty() || ignored(p)) {
            return false;
        }
        String name = fileName(p);
        return name.equals("pom.xml") || name.endsWith(".gradle") || name.endsWith(".gradle.kts")
                || name.equals("gradle.properties") || name.equals("gradle-wrapper.properties") || isSource(p)
                || name.equals("spring.factories") || name.endsWith("AutoConfiguration.imports")
                || com.n3h4a.radar.scan.ConfigFile.isConfig(p) || FileChecks.isDockerfile(p) || FileChecks.isCi(p)
                || FileChecks.mayHoldJvmFlags(p);
    }

    static boolean isSource(String p) {
        return (p.endsWith(".java") || p.endsWith(".kt") || p.endsWith(".groovy")) && !fileName(p).equals("build.gradle");
    }

    static boolean ignored(String p) {
        return p.startsWith(".git/") || p.contains("/target/") || p.startsWith("target/") || p.contains("/build/")
                && !p.contains("src/") || p.startsWith("build/") || p.contains("node_modules/") || p.contains("/.gradle/")
                || p.startsWith(".gradle/") || p.contains("/.idea/") || p.startsWith(".idea/") || p.contains("/.mvn/wrapper/")
                || p.startsWith(".mvn/wrapper/");
    }

    static String fileName(String p) {
        return p.substring(p.lastIndexOf('/') + 1);
    }

    static String normalise(String p) {
        String s = p.replace('\\', '/');
        while (s.startsWith("./")) {
            s = s.substring(2);
        }
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        List<String> parts = new ArrayList<>();
        for (String part : s.split("/")) {
            if (part.isEmpty() || part.equals(".")) {
                continue;
            }
            if (part.equals("..")) {
                if (!parts.isEmpty()) {
                    parts.remove(parts.size() - 1);
                }
                continue;
            }
            parts.add(part);
        }
        return String.join("/", parts);
    }

    private static String join(String dir, String rel) {
        return dir.isEmpty() ? rel : dir + "/" + rel;
    }
}
