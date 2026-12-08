package com.n3h4a.radar.scan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.n3h4a.radar.model.Dep;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Version;

/**
 * Reads build.gradle and build.gradle.kts. Gradle scripts are programs, so this does not try to evaluate them;
 * it reads the forms that real projects use to declare plugins, dependencies and the Java level, and resolves
 * simple variables from ext blocks, Kotlin vals and gradle.properties.
 */
public final class GradleReader {

    private GradleReader() {
    }

    public static Module read(String path, String text, Map<String, String> gradleProperties) {
        Module m = new Module(Module.Build.GRADLE, path);
        Map<String, String> vars = new LinkedHashMap<>(gradleProperties);
        String[] lines = text.split("\n", -1);
        // pass 1: variables
        for (String raw : lines) {
            String l = stripComment(raw).trim();
            assignment(l, vars);
        }
        m.properties.putAll(vars);
        boolean inDependencies = false;
        int depth = 0;
        for (int i = 0; i < lines.length; i++) {
            String l = stripComment(lines[i]).trim();
            int lineNo = i + 1;
            if (l.startsWith("dependencies") && l.contains("{")) {
                inDependencies = true;
                depth = 0;
            }
            if (inDependencies) {
                for (char c : l.toCharArray()) {
                    if (c == '{') {
                        depth++;
                    } else if (c == '}') {
                        depth--;
                    }
                }
            }
            // plugin declarations
            if (l.contains("org.springframework.boot") && l.contains("version")
                    && (l.startsWith("id") || l.contains("id(") || l.contains(" id "))) {
                String v = afterKeyword(l.substring(l.indexOf("org.springframework.boot")), "version", vars);
                if (v != null) {
                    m.bootVersion = v;
                    m.bootVersionLine = lineNo;
                }
            }
            if (l.contains("io.spring.dependency-management") || l.contains("spring-boot-gradle-plugin")) {
                for (String s : strings(l)) {
                    if (s.startsWith("org.springframework.boot:spring-boot-gradle-plugin:")) {
                        m.bootVersion = expand(s.substring(s.lastIndexOf(':') + 1), vars);
                        m.bootVersionLine = lineNo;
                    }
                }
            }
            // java level
            if (l.startsWith("sourceCompatibility") || l.startsWith("targetCompatibility") || l.contains("languageVersion")
                    || l.startsWith("jvmToolchain") || l.contains("jvmTarget") || l.startsWith("java.sourceCompatibility")
                    || l.startsWith("options.release") || l.contains("release.set(")) {
                int f = javaLevel(l, vars);
                if (f > 0 && (m.javaVersion < 0 || l.contains("languageVersion") || l.startsWith("jvmToolchain")
                        || l.startsWith("sourceCompatibility"))) {
                    m.javaVersion = f;
                    m.javaVersionLine = lineNo;
                }
            }
            if (l.contains("-parameters")) {
                m.compilerParameters = true;
            }
            // dependencies: "g:a:v" strings, and group: 'g', name: 'a', version: 'v'
            boolean bom = l.contains("mavenBom") || l.contains("platform(") || l.contains("enforcedPlatform(");
            for (String s : strings(l)) {
                String[] parts = expand(s, vars).split(":");
                if (parts.length >= 2 && parts.length <= 4 && looksLikeGroup(parts[0]) && !parts[1].isEmpty()
                        && !s.contains(" ") && !s.contains("/")) {
                    String v = parts.length >= 3 ? parts[2] : null;
                    Dep d = new Dep(parts[0], parts[1], v, configuration(l), path, lineNo, bom);
                    m.dependencies.add(d);
                    if (bom && parts[0].equals("org.springframework.boot") && parts[1].equals("spring-boot-dependencies")
                            && m.bootVersion == null) {
                        m.bootVersion = v;
                        m.bootVersionLine = lineNo;
                    }
                    if (bom && parts[0].equals("org.springframework.cloud") && parts[1].equals("spring-cloud-dependencies")) {
                        m.springCloudVersion = v;
                        m.springCloudLine = lineNo;
                    }
                }
            }
            if (l.contains("group:") && l.contains("name:")) {
                String g = named(l, "group:", vars);
                String a = named(l, "name:", vars);
                String v = named(l, "version:", vars);
                if (g != null && a != null) {
                    m.dependencies.add(new Dep(g, a, v, configuration(l), path, lineNo, false));
                }
            }
            if (inDependencies && l.contains("project(")) {
                String s = l.substring(l.indexOf("project(") + 8);
                List<String> q = strings(s);
                if (!q.isEmpty()) {
                    String ref = q.get(0);
                    m.internalDeps.add(ref.substring(ref.lastIndexOf(':') + 1));
                }
            }
            if (inDependencies && depth <= 0 && l.contains("}")) {
                inDependencies = false;
            }
        }
        if (m.springCloudVersion == null && vars.containsKey("springCloudVersion")) {
            m.springCloudVersion = vars.get("springCloudVersion");
        }
        if (m.bootVersion == null && vars.containsKey("springBootVersion")) {
            m.bootVersion = vars.get("springBootVersion");
        }
        return m;
    }

    /** Project names from settings.gradle(.kts): include 'a', ':b:c', "d". */
    public static List<String> includes(String settings) {
        List<String> out = new ArrayList<>();
        for (String raw : settings.split("\n")) {
            String l = stripComment(raw).trim();
            if (l.startsWith("include")) {
                for (String s : strings(l)) {
                    String p = s.startsWith(":") ? s.substring(1) : s;
                    out.add(p.replace(':', '/'));
                }
            }
        }
        return out;
    }

    /** The Gradle version from gradle/wrapper/gradle-wrapper.properties, or null. */
    public static String wrapperVersion(String props) {
        int i = props.indexOf("gradle-");
        while (i >= 0) {
            int j = i + 7;
            int k = j;
            while (k < props.length() && (Character.isDigit(props.charAt(k)) || props.charAt(k) == '.')) {
                k++;
            }
            if (k > j && props.startsWith("-", k)) {
                String v = props.substring(j, k);
                return v.endsWith(".") ? v.substring(0, v.length() - 1) : v;
            }
            i = props.indexOf("gradle-", i + 1);
        }
        return null;
    }

    public static Map<String, String> properties(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String raw : text.split("\n")) {
            String l = raw.trim();
            int eq = l.indexOf('=');
            if (l.isEmpty() || l.startsWith("#") || eq <= 0) {
                continue;
            }
            out.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------

    private static void assignment(String l, Map<String, String> vars) {
        String t = l;
        for (String prefix : new String[] {"ext.", "val ", "var ", "def ", "extra[\"", "set(\""}) {
            if (t.startsWith(prefix)) {
                t = t.substring(prefix.length());
            }
        }
        if (l.startsWith("set(\"") || l.startsWith("extra[\"")) {
            List<String> q = strings(l);
            if (q.size() >= 2) {
                vars.put(q.get(0), q.get(1));
            }
            return;
        }
        int eq = t.indexOf('=');
        if (eq <= 0 || t.indexOf('(') >= 0 && t.indexOf('(') < eq) {
            return;
        }
        String name = t.substring(0, eq).trim();
        int colon = name.indexOf(':');
        if (colon > 0) {
            name = name.substring(0, colon).trim(); // Kotlin: val x: String = "..."
        }
        if (name.isEmpty() || !Character.isJavaIdentifierStart(name.charAt(0))) {
            return;
        }
        for (int i = 1; i < name.length(); i++) {
            if (!Character.isJavaIdentifierPart(name.charAt(i))) {
                return;
            }
        }
        List<String> q = strings(t.substring(eq + 1));
        if (q.size() == 1) {
            vars.put(name, q.get(0));
        }
    }

    private static int javaLevel(String l, Map<String, String> vars) {
        String v = l;
        int eq = v.indexOf('=');
        if (eq >= 0) {
            v = v.substring(eq + 1).trim();
        } else if (v.contains("(")) {
            v = v.substring(v.indexOf('(') + 1);
        }
        List<String> q = strings(v);
        if (!q.isEmpty()) {
            v = expand(q.get(0), vars);
        } else if (vars.containsKey(v.trim())) {
            v = vars.get(v.trim());
        }
        if (v.contains("JavaVersion.VERSION_")) {
            v = v.substring(v.indexOf("JavaVersion.VERSION_"));
        } else if (v.contains("JavaLanguageVersion.of(")) {
            v = v.substring(v.indexOf("JavaLanguageVersion.of("));
        } else if (v.contains("JvmTarget.JVM_")) {
            v = v.substring(v.indexOf("JvmTarget.JVM_") + 14).replace('_', '.');
        }
        return Version.javaFeature(v);
    }

    private static String afterKeyword(String l, String kw, Map<String, String> vars) {
        int i = l.lastIndexOf(kw);
        if (i < 0) {
            return null;
        }
        List<String> q = strings(l.substring(i + kw.length()));
        if (!q.isEmpty()) {
            return expand(q.get(0), vars);
        }
        String rest = l.substring(i + kw.length()).trim();
        return vars.get(rest);
    }

    private static String named(String l, String key, Map<String, String> vars) {
        int i = l.indexOf(key);
        if (i < 0) {
            return null;
        }
        List<String> q = strings(l.substring(i + key.length()));
        return q.isEmpty() ? null : expand(q.get(0), vars);
    }

    private static String configuration(String l) {
        int i = 0;
        while (i < l.length() && Character.isJavaIdentifierPart(l.charAt(i))) {
            i++;
        }
        String c = l.substring(0, i);
        return c.toLowerCase().contains("test") ? "test" : c;
    }

    private static boolean looksLikeGroup(String g) {
        if (g.isEmpty() || g.indexOf('.') < 0) {
            return false;
        }
        for (int i = 0; i < g.length(); i++) {
            char c = g.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_')) {
                return false;
            }
        }
        return true;
    }

    static String expand(String s, Map<String, String> vars) {
        if (s == null || s.indexOf('$') < 0) {
            return s;
        }
        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '$') {
                String name;
                int end;
                if (i + 1 < s.length() && s.charAt(i + 1) == '{') {
                    end = s.indexOf('}', i);
                    if (end < 0) {
                        b.append(s.substring(i));
                        break;
                    }
                    name = s.substring(i + 2, end).trim();
                    end++;
                } else {
                    end = i + 1;
                    while (end < s.length() && (Character.isJavaIdentifierPart(s.charAt(end)) || s.charAt(end) == '.')) {
                        end++;
                    }
                    name = s.substring(i + 1, end);
                }
                if (name.startsWith("property(\"") && name.endsWith("\")")) {
                    name = name.substring(10, name.length() - 2);
                }
                for (String prefix : new String[] {"project.", "rootProject.", "ext.", "extra."}) {
                    if (name.startsWith(prefix)) {
                        name = name.substring(prefix.length());
                    }
                }
                String v = vars.get(name);
                b.append(v != null ? v : s.substring(i, end));
                i = end;
            } else {
                b.append(c);
                i++;
            }
        }
        return b.toString();
    }

    static List<String> strings(String l) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < l.length()) {
            char c = l.charAt(i);
            if (c == '"' || c == '\'') {
                int j = l.indexOf(c, i + 1);
                if (j < 0) {
                    break;
                }
                out.add(l.substring(i + 1, j));
                i = j + 1;
            } else {
                i++;
            }
        }
        return out;
    }

    private static String stripComment(String l) {
        int i = l.indexOf("//");
        if (i >= 0 && (i == 0 || l.charAt(i - 1) != ':')) {
            return l.substring(0, i);
        }
        return l;
    }
}
