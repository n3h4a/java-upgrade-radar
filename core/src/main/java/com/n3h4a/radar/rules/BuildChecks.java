package com.n3h4a.radar.rules;

import java.util.List;

import com.n3h4a.radar.model.Dep;
import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;
import com.n3h4a.radar.model.Version;

/** Rules about what the build files declare: Java level, framework versions, and libraries that must move. */
public final class BuildChecks {

    private BuildChecks() {
    }

    public static void check(Module m, Context ctx, java.util.Map<String, String> files, List<Finding> out) {
        String[] lines = linesOf(files, m.file);
        String name = m.name();

        // Java level: only where it is declared, not where it is inherited
        if (m.javaVersionLine > 0 && m.javaVersion > 0) {
            if (m.javaVersion < 17) {
                out.add(new Finding(Catalog.BUILD_JAVA_LEVEL_17, m.file, m.javaVersionLine, line(lines, m.javaVersionLine),
                        "Java " + m.javaVersion + " -> 17", name));
            }
            if (m.javaVersion < 21 && ctx.targetJava >= 21) {
                out.add(new Finding(Catalog.BUILD_JAVA_LEVEL_21, m.file, m.javaVersionLine, line(lines, m.javaVersionLine),
                        "Java " + m.javaVersion + " -> 21", name));
            }
        }

        boolean boot2 = ctx.springBoot && Version.known(m.bootVersion) && Version.major(m.bootVersion) < 3;
        if (m.bootVersionLine > 0 && Version.known(m.bootVersion) && Version.major(m.bootVersion) == 2) {
            String file = m.bootVersionFile != null ? m.bootVersionFile : m.file;
            String ev = m.bootVersionEvidence != null ? m.bootVersionEvidence : line(linesOf(files, file), m.bootVersionLine);
            int minor = minor(m.bootVersion);
            if (minor < 7) {
                for (int v = minor; v < 7; v++) {
                    out.add(new Finding(Catalog.BOOT_TO_2_7, file, m.bootVersionLine, ev,
                            "Spring Boot 2." + v + " -> 2." + (v + 1), name));
                }
            }
            out.add(new Finding(Catalog.BOOT_TO_3, file, m.bootVersionLine, ev, "Spring Boot " + m.bootVersion + " -> 3.x", name));
        }
        if (m.springCloudLine > 0 && m.springCloudVersion != null && boot2 && oldCloudTrain(m.springCloudVersion)) {
            String file = m.springCloudFile != null ? m.springCloudFile : m.file;
            String ev = m.springCloudEvidence != null ? m.springCloudEvidence : line(lines, m.springCloudLine);
            out.add(new Finding(Catalog.CLOUD_VERSION, file, m.springCloudLine, ev,
                    "Spring Cloud " + m.springCloudVersion + " -> 2022.0 or later", name));
        }

        for (Dep d : m.dependencies) {
            if (ctx.projectArtifacts.contains(d.artifact)) {
                continue;
            }
            dependency(m, d, ctx, boot2, d.file.equals(m.file) ? lines : linesOf(files, d.file), out);
        }
        for (Dep p : m.plugins) {
            plugin(m, p, ctx, p.file.equals(m.file) ? lines : linesOf(files, p.file), out);
        }

        if (m.build == Module.Build.MAVEN && boot2 && !m.usesBootParent() && !m.compilerParameters
                && !m.packaging.equals("pom") && ctx.usesSpringMvcParams) {
            out.add(new Finding(Catalog.SF_PARAMETER_NAMES, m.file, 1, "", "No -parameters in " + m.file, name));
        }
    }

    private static void dependency(Module m, Dep d, Context ctx, boolean boot2, String[] lines, List<Finding> out) {
        String g = d.group;
        String a = d.artifact;
        String v = d.version;
        String name = m.name();
        String ev = line(lines, d.line);
        if (g.equals("org.projectlombok") && a.equals("lombok") && Version.known(v)) {
            if (Version.older(v, "1.18.22")) {
                out.add(new Finding(Catalog.BUILD_LOMBOK, Phase.JAVA_17, Severity.BLOCKER, d.file, d.line, ev,
                        "lombok " + v + " -> 1.18.30 or later", name));
            } else if (Version.older(v, "1.18.30") && ctx.targetJava >= 21) {
                out.add(new Finding(Catalog.BUILD_LOMBOK, Phase.JAVA_21, Severity.BLOCKER, d.file, d.line, ev,
                        "lombok " + v + " -> 1.18.30 or later", name));
            }
        }
        if (g.equals("org.mockito") && (a.equals("mockito-core") || a.equals("mockito-inline")
                || a.equals("mockito-junit-jupiter")) && Version.older(v, "5.0.0") && ctx.targetJava >= 21) {
            out.add(new Finding(Catalog.BUILD_MOCKITO, d.file, d.line, ev, "mockito " + v + " -> 5.x", name));
        }
        if (g.equals("net.bytebuddy") && Version.older(v, "1.14.0") && ctx.targetJava >= 21) {
            out.add(new Finding(Catalog.BUILD_MOCKITO, d.file, d.line, ev, "byte-buddy " + v + " -> 1.14 or later", name));
        }
        if (g.equals("org.powermock")) {
            out.add(new Finding(Catalog.BUILD_POWERMOCK, d.file, d.line, ev, a, name));
        }
        if (g.equals("org.jacoco") && a.equals("org.jacoco.agent")) {
            jacoco(v, d, name, ctx, ev, out);
        }
        if (!ctx.springBoot || !boot2 && Version.known(m.bootVersion)) {
            return;
        }
        // Spring Boot 3 / Jakarta
        String javaxReplacement = javaxArtifact(g, a, v);
        if (javaxReplacement != null) {
            out.add(new Finding(Catalog.BOOT_JAKARTA_DEPS, d.file, d.line, ev, g + ":" + a + " -> " + javaxReplacement, name));
        }
        if (g.equals("org.springframework.cloud")) {
            if (a.contains("sleuth")) {
                out.add(new Finding(Catalog.CLOUD_REMOVED, d.file, d.line, ev, a + " -> Micrometer Tracing", name));
            } else if (a.contains("netflix-hystrix") || a.contains("netflix-ribbon") || a.contains("netflix-zuul")
                    || a.contains("netflix-turbine") || a.contains("archaius")) {
                out.add(new Finding(Catalog.CLOUD_REMOVED, d.file, d.line, ev, a + " was removed from Spring Cloud", name));
            }
        }
        if (g.equals("io.springfox")) {
            out.add(new Finding(Catalog.API_SPRINGFOX, d.file, d.line, ev, a + " -> springdoc-openapi 2", name));
        }
        if (g.equals("org.springdoc") && (a.equals("springdoc-openapi-ui") || a.equals("springdoc-openapi-webmvc-core")
                || a.equals("springdoc-openapi-webflux-ui") || a.equals("springdoc-openapi-common")
                || a.equals("springdoc-openapi-data-rest") || a.equals("springdoc-openapi-security"))) {
            out.add(new Finding(Catalog.LIB_REMOVED_SUPPORT, d.file, d.line, ev, a + " (1.x) -> springdoc-openapi-starter-* 2.x", name));
        }
        if (g.equals("net.sf.ehcache")) {
            out.add(new Finding(Catalog.LIB_REMOVED_SUPPORT, d.file, d.line, ev, "Ehcache 2 -> Ehcache 3 (org.ehcache, jakarta classifier)", name));
        }
        if (a.equals("thymeleaf-extras-springsecurity5") || a.equals("thymeleaf-extras-springsecurity4")) {
            out.add(new Finding(Catalog.LIB_REMOVED_SUPPORT, d.file, d.line, ev, a + " -> thymeleaf-extras-springsecurity6", name));
        }
        if (a.equals("elasticsearch-rest-high-level-client")) {
            out.add(new Finding(Catalog.LIB_REMOVED_SUPPORT, d.file, d.line, ev, "RestHighLevelClient -> co.elastic.clients:elasticsearch-java", name));
        }
        String integration = bootIntegration(g, a, v);
        if (integration != null) {
            boolean oauth = g.startsWith("org.springframework.security.oauth") || a.equals("spring-cloud-starter-oauth2");
            out.add(new Finding(oauth ? Catalog.SEC_LEGACY_OAUTH : Catalog.LIB_REMOVED_SUPPORT, d.file, d.line, ev, integration, name));
        }
        if (g.equals("org.hibernate") && (a.equals("hibernate-entitymanager")
                || (a.equals("hibernate-core") && Version.known(v) && Version.major(v) < 6)
                || (a.startsWith("hibernate-") && Version.known(v) && Version.major(v) == 5 && !a.equals("hibernate-validator")))) {
            out.add(new Finding(Catalog.HIB_DEPS, d.file, d.line, ev, a + (v == null ? "" : " " + v) + " -> org.hibernate.orm 6.x", name));
        }
        if (g.equals("org.hibernate") && a.equals("hibernate-validator") && Version.known(v) && Version.major(v) < 8) {
            out.add(new Finding(Catalog.BOOT_JAKARTA_DEPS, d.file, d.line, ev, "hibernate-validator " + v + " -> 8.x (Jakarta)", name));
        }
        if (g.equals("com.vladmihalcea") && a.startsWith("hibernate-types")) {
            out.add(new Finding(Catalog.HIB_DEPS, d.file, d.line, ev, a + " -> io.hypersistence:hypersistence-utils-hibernate-6x", name));
        }
    }

    /**
     * Third-party Spring Boot integrations whose Boot 2 line does not work on Boot 3.
     * Each row: group, artifact (or prefix ending in '*'), first version that supports Boot 3 (null = none), advice.
     */
    private static final String[][] BOOT_INTEGRATIONS = {
            {"de.codecentric", "spring-boot-admin-*", "3.0.0", "Spring Boot Admin 3.x"},
            {"de.codecentric", "chaos-monkey-spring-boot", "3.0.0", "Chaos Monkey for Spring Boot 3.x"},
            {"org.mybatis.spring.boot", "mybatis-spring-boot-*", "3.0.0", "mybatis-spring-boot-starter 3.x"},
            {"com.github.ulisesbocchio", "jasypt-spring-boot*", "3.0.5", "jasypt-spring-boot 3.0.5 or later"},
            {"com.graphql-java-kickstart", "graphql-spring-boot-*", "15.0.0", "graphql-spring-boot-starter 15 or Spring for GraphQL"},
            {"com.okta.spring", "okta-spring-boot-starter", "3.0.0", "okta-spring-boot-starter 3.x"},
            {"io.github.resilience4j", "resilience4j-spring-boot2", null, "io.github.resilience4j:resilience4j-spring-boot3"},
            {"com.alibaba", "druid-spring-boot-starter", null, "com.alibaba:druid-spring-boot-3-starter"},
            {"com.github.xiaoymin", "knife4j-*", null, "knife4j-openapi3-jakarta-spring-boot-starter (springdoc based)"},
            {"org.springframework.security.oauth", "spring-security-oauth2", null, "Spring Security OAuth2 resource server / client, or Spring Authorization Server"},
            {"org.springframework.security.oauth.boot", "spring-security-oauth2-autoconfigure", null, "Spring Security OAuth2 resource server / client, or Spring Authorization Server"},
            {"org.springframework.cloud", "spring-cloud-starter-oauth2", null, "Spring Security OAuth2 resource server / client, or Spring Authorization Server"},
            {"org.keycloak", "keycloak-spring-*", null, "Spring Security's own OAuth2 resource server / client support (the Keycloak adapters are discontinued)"},
            {"org.jolokia", "jolokia-core", null, "Boot 3 removed the Jolokia actuator endpoint; drop it or use the Jolokia 2 agent"},
    };

    static String bootIntegration(String g, String a, String v) {
        for (String[] row : BOOT_INTEGRATIONS) {
            if (!g.equals(row[0])) {
                continue;
            }
            String pattern = row[1];
            boolean match = pattern.endsWith("*") ? a.startsWith(pattern.substring(0, pattern.length() - 1)) : a.equals(pattern);
            if (!match || a.contains("jakarta")) {
                continue;
            }
            if (row[2] != null && (!Version.known(v) || !Version.older(v, row[2]))) {
                return null;
            }
            return a + (v == null ? "" : " " + v) + " -> " + row[3];
        }
        return null;
    }

    private static void plugin(Module m, Dep p, Context ctx, String[] lines, List<Finding> out) {
        String ev = line(lines, p.line);
        if (p.artifact.equals("jacoco-maven-plugin")) {
            jacoco(p.version, p, m.name(), ctx, ev, out);
        }
        if (p.artifact.equals("maven-compiler-plugin") && Version.older(p.version, "3.8.0")) {
            out.add(new Finding(Catalog.BUILD_COMPILER_PLUGIN, p.file, p.line, ev, "maven-compiler-plugin " + p.version
                    + " -> 3.13", m.name()));
        }
    }

    private static void jacoco(String v, Dep d, String module, Context ctx, String ev, List<Finding> out) {
        if (Version.older(v, "0.8.7")) {
            out.add(new Finding(Catalog.BUILD_JACOCO, Phase.JAVA_17, Severity.BLOCKER, d.file, d.line, ev,
                    "jacoco " + v + " -> 0.8.12", module));
        } else if (Version.older(v, "0.8.11") && ctx.targetJava >= 21) {
            out.add(new Finding(Catalog.BUILD_JACOCO, Phase.JAVA_21, Severity.BLOCKER, d.file, d.line, ev,
                    "jacoco " + v + " -> 0.8.12", module));
        }
    }

    /** Gradle wrapper version against what Java 17, Spring Boot 3 and Java 21 need. */
    public static void gradle(String file, String text, String version, Context ctx, List<Finding> out) {
        if (!Version.known(version)) {
            return;
        }
        int line = 1;
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains("distributionUrl")) {
                line = i + 1;
            }
        }
        String ev = line(lines, line);
        if (Version.older(version, "7.3")) {
            out.add(new Finding(Catalog.BUILD_GRADLE, Phase.JAVA_17, Severity.BLOCKER, file, line, ev,
                    "Gradle " + version + " cannot run on Java 17 (needs 7.3+)", null));
        } else if (ctx.springBoot && Version.older(version, "7.5") && !bootThree(ctx)) {
            out.add(new Finding(Catalog.BUILD_GRADLE, Phase.BOOT_3, Severity.BLOCKER, file, line, ev,
                    "Gradle " + version + " is too old for the Spring Boot 3 plugin (needs 7.5+)", null));
        } else if (Version.older(version, "8.5") && ctx.targetJava >= 21) {
            out.add(new Finding(Catalog.BUILD_GRADLE, Phase.JAVA_21, Severity.BLOCKER, file, line, ev,
                    "Gradle " + version + " cannot run on Java 21 (needs 8.5+)", null));
        }
    }

    private static boolean bootThree(Context ctx) {
        return Version.known(ctx.bootVersion) && Version.major(ctx.bootVersion) >= 3;
    }

    /** The jakarta artifact that replaces a javax-era one, or null. */
    static String javaxArtifact(String g, String a, String v) {
        switch (g) {
            case "javax.servlet":
                return a.startsWith("jstl") ? "jakarta.servlet.jsp.jstl:jakarta.servlet.jsp.jstl-api" : "jakarta.servlet:jakarta.servlet-api";
            case "javax.persistence":
                return "jakarta.persistence:jakarta.persistence-api";
            case "javax.validation":
                return "jakarta.validation:jakarta.validation-api";
            case "javax.xml.bind":
                return "jakarta.xml.bind:jakarta.xml.bind-api";
            case "javax.annotation":
                return a.equals("javax.annotation-api") || a.equals("jsr250-api") ? "jakarta.annotation:jakarta.annotation-api" : null;
            case "javax.transaction":
                return "jakarta.transaction:jakarta.transaction-api";
            case "javax.inject":
                return "jakarta.inject:jakarta.inject-api";
            case "javax.ws.rs":
                return "jakarta.ws.rs:jakarta.ws.rs-api";
            case "javax.mail":
            case "com.sun.mail":
                return a.contains("javax.mail") || a.equals("mail") ? "org.eclipse.angus:jakarta.mail" : null;
            case "javax.activation":
                return "jakarta.activation:jakarta.activation-api";
            case "javax.websocket":
                return "jakarta.websocket:jakarta.websocket-api";
            case "javax.jms":
                return "jakarta.jms:jakarta.jms-api";
            case "javax.el":
                return "jakarta.el:jakarta.el-api";
            case "org.glassfish.jaxb":
            case "com.sun.xml.bind":
                return Version.known(v) && Version.major(v) < 3 ? g + ":" + a + " 4.x" : null;
            default:
                return null;
        }
    }

    static boolean oldCloudTrain(String v) {
        if (v.isEmpty() || v.indexOf('$') >= 0) {
            return false;
        }
        if (Character.isDigit(v.charAt(0))) {
            return Version.older(v, "2022.0.0");
        }
        return true; // Angel ... Hoxton: named trains all predate 2020.0
    }

    static int minor(String v) {
        String[] p = v.split("\\.");
        if (p.length < 2) {
            return 0;
        }
        int n = 0;
        for (char c : p[1].toCharArray()) {
            if (!Character.isDigit(c)) {
                break;
            }
            n = n * 10 + (c - '0');
        }
        return n;
    }

    static String[] linesOf(java.util.Map<String, String> files, String path) {
        String text = files.get(path);
        return text == null ? new String[0] : text.split("\n", -1);
    }

    static String line(String[] lines, int line) {
        return line >= 1 && line <= lines.length ? lines[line - 1].trim() : "";
    }
}
