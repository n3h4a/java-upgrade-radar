package com.n3h4a.radar.scan;

import java.util.List;

import com.n3h4a.radar.model.Dep;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Version;

/** Reads a pom.xml into a {@link Module}. Property references are resolved later, across the reactor. */
public final class PomReader {

    private PomReader() {
    }

    public static Module read(String path, String xml) {
        Xml.Element p = Xml.parse(xml);
        if (!p.name.equals("project")) {
            throw new ParseException(path + " is not a Maven POM", p.line);
        }
        Module m = new Module(Module.Build.MAVEN, path);
        m.groupId = p.text("groupId");
        m.artifactId = p.text("artifactId");
        m.version = p.text("version");
        if (p.child("packaging") != null) {
            m.packaging = p.text("packaging");
        }
        Xml.Element parent = p.child("parent");
        if (parent != null) {
            m.parentGroupId = parent.text("groupId");
            m.parentArtifactId = parent.text("artifactId");
            m.parentVersion = parent.text("version");
            m.parentRelativePath = parent.child("relativePath") == null ? "../pom.xml" : parent.text("relativePath");
            if (m.groupId.isEmpty()) {
                m.groupId = m.parentGroupId;
            }
            if (m.usesBootParent() || ("org.springframework.boot".equals(m.parentGroupId)
                    && "spring-boot-dependencies".equals(m.parentArtifactId))) {
                m.bootVersion = m.parentVersion;
                m.bootVersionLine = parent.line;
            }
        }
        Xml.Element props = p.child("properties");
        if (props != null) {
            for (Xml.Element e : props.children) {
                m.properties.put(e.name, e.text());
                m.propertyLines.put(e.name, e.line);
            }
        }
        Xml.Element modules = p.child("modules");
        if (modules != null) {
            for (Xml.Element e : modules.all("module")) {
                m.childModules.add(e.text());
            }
        }
        readDeps(m, p.child("dependencies"), false);
        Xml.Element dm = p.path("dependencyManagement", "dependencies");
        readDeps(m, dm, true);
        readPlugins(m, p.path("build", "plugins"), false);
        readPlugins(m, p.path("build", "pluginManagement", "plugins"), true);
        // profiles often hold the same things; include their dependencies and plugins too
        Xml.Element profiles = p.child("profiles");
        if (profiles != null) {
            for (Xml.Element prof : profiles.all("profile")) {
                readDeps(m, prof.child("dependencies"), false);
                readPlugins(m, prof.path("build", "plugins"), false);
            }
        }
        return m;
    }

    private static void readDeps(Module m, Xml.Element deps, boolean managed) {
        if (deps == null) {
            return;
        }
        for (Xml.Element d : deps.all("dependency")) {
            String v = d.child("version") == null ? null : d.text("version");
            Dep dep = new Dep(d.text("groupId"), d.text("artifactId"), v, d.text("scope"), m.file, d.line, managed);
            m.dependencies.add(dep);
        }
    }

    private static void readPlugins(Module m, Xml.Element plugins, boolean managed) {
        if (plugins == null) {
            return;
        }
        for (Xml.Element pl : plugins.all("plugin")) {
            String g = pl.child("groupId") == null ? "org.apache.maven.plugins" : pl.text("groupId");
            String v = pl.child("version") == null ? null : pl.text("version");
            m.plugins.add(new Dep(g, pl.text("artifactId"), v, null, m.file, pl.line, managed));
            if (pl.text("artifactId").equals("maven-compiler-plugin")) {
                Xml.Element cfg = pl.child("configuration");
                if (cfg != null) {
                    for (String k : new String[] {"release", "target", "source"}) {
                        if (cfg.child(k) != null && m.javaVersion < 0) {
                            m.properties.put("radar.compiler." + k, cfg.text(k));
                            m.javaVersionLine = cfg.child(k).line;
                        }
                    }
                    if (cfg.child("parameters") != null && cfg.text("parameters").equals("true")) {
                        m.compilerParameters = true;
                    }
                    Xml.Element args = cfg.child("compilerArgs");
                    if (args != null) {
                        for (Xml.Element a : args.children) {
                            if (a.text().equals("-parameters")) {
                                m.compilerParameters = true;
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Resolves ${...} references using the module's own properties and those of its parents in the same
     * repository, then works out the Java level and the Spring Boot / Spring Cloud versions.
     */
    public static void resolve(Module m, List<Module> chain) {
        java.util.Map<Dep, String> raw = new java.util.HashMap<>();
        for (Dep d : m.dependencies) {
            raw.put(d, d.version);
            d.version = expand(d.version, m, chain);
        }
        for (Dep d : m.plugins) {
            raw.put(d, d.version);
            d.version = expand(d.version, m, chain);
        }
        m.parentVersion = expand(m.parentVersion, m, chain);
        if (m.bootVersion != null) {
            m.bootVersion = expand(m.bootVersion, m, chain);
        }
        for (Dep d : m.dependencies) {
            if (d.managed && d.group.equals("org.springframework.boot") && d.artifact.equals("spring-boot-dependencies")
                    && m.bootVersion == null) {
                m.bootVersion = d.version;
                m.bootVersionLine = d.line;
                Module owner = definedIn(raw.get(d), m, chain);
                if (owner != null) {
                    String key = propertyName(raw.get(d));
                    m.bootVersionFile = owner.file;
                    m.bootVersionLine = owner.propertyLines.get(key);
                    m.bootVersionEvidence = "<" + key + ">" + d.version + "</" + key + ">";
                }
            }
            if (d.managed && d.group.equals("org.springframework.cloud")
                    && d.artifact.equals("spring-cloud-dependencies")) {
                m.springCloudVersion = d.version;
                m.springCloudLine = d.line;
                Module owner = definedIn(raw.get(d), m, chain);
                if (owner != null) {
                    String key = propertyName(raw.get(d));
                    m.springCloudFile = owner.file;
                    m.springCloudLine = owner.propertyLines.get(key);
                    m.springCloudEvidence = "<" + key + ">" + d.version + "</" + key + ">";
                }
            }
        }
        for (Dep d : m.plugins) {
            if (d.artifact.equals("spring-boot-maven-plugin") && m.bootVersion == null && Version.known(d.version)) {
                m.bootVersion = d.version;
                m.bootVersionLine = d.line;
            }
        }
        String[] keys = {"radar.compiler.release", "maven.compiler.release", "java.version", "radar.compiler.target",
            "maven.compiler.target", "radar.compiler.source", "maven.compiler.source", "jdk.version", "java.target"};
        for (String k : keys) {
            String v = lookup(k, m, chain);
            if (v != null) {
                int f = Version.javaFeature(expand(v, m, chain));
                if (f > 0) {
                    m.javaVersion = f;
                    if (!m.properties.containsKey(k)) {
                        m.javaVersionLine = 0; // inherited: the finding belongs to the pom that declares it
                    } else if (m.propertyLines.containsKey(k)) {
                        m.javaVersionLine = m.propertyLines.get(k);
                    }
                    break;
                }
            }
        }
        if (m.javaVersion < 0 && m.bootVersion != null) {
            // spring-boot-starter-parent defaults java.version to 1.8 (2.x) or 17 (3.x)
            m.javaVersion = Version.major(m.bootVersion) >= 3 ? 17 : 8;
        }
    }

    /** For a version written as exactly "${name}", the module (this one or a parent) whose pom defines name. */
    static Module definedIn(String rawVersion, Module m, List<Module> chain) {
        String key = propertyName(rawVersion);
        if (key == null) {
            return null;
        }
        if (m.propertyLines.containsKey(key)) {
            return m;
        }
        for (Module p : chain) {
            if (p.propertyLines.containsKey(key)) {
                return p;
            }
        }
        return null;
    }

    static String propertyName(String raw) {
        if (raw == null || !raw.startsWith("${") || !raw.endsWith("}") || raw.indexOf('}') != raw.length() - 1) {
            return null;
        }
        return raw.substring(2, raw.length() - 1);
    }

    static String lookup(String key, Module m, List<Module> chain) {
        if (m.properties.containsKey(key)) {
            return m.properties.get(key);
        }
        for (Module p : chain) {
            if (p.properties.containsKey(key)) {
                return p.properties.get(key);
            }
        }
        return null;
    }

    static String expand(String v, Module m, List<Module> chain) {
        if (v == null) {
            return null;
        }
        String out = v;
        for (int guard = 0; guard < 5 && out.contains("${"); guard++) {
            int s = out.indexOf("${");
            int e = out.indexOf('}', s);
            if (e < 0) {
                break;
            }
            String key = out.substring(s + 2, e);
            String val = key.equals("project.version") || key.equals("version") ? m.version
                    : key.equals("project.parent.version") ? m.parentVersion : lookup(key, m, chain);
            if (val == null) {
                break;
            }
            out = out.substring(0, s) + val + out.substring(e + 1);
        }
        return out;
    }
}
