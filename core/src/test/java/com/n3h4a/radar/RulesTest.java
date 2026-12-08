package com.n3h4a.radar;

import static com.n3h4a.radar.Fixtures.bootPom;
import static com.n3h4a.radar.Fixtures.count;
import static com.n3h4a.radar.Fixtures.dep;
import static com.n3h4a.radar.Fixtures.first;
import static com.n3h4a.radar.Fixtures.has;
import static com.n3h4a.radar.Fixtures.project;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;
import com.n3h4a.radar.rules.Catalog;
import com.n3h4a.radar.rules.Rule;

class RulesTest {

    static final String BOOT2 = bootPom("2.7.18", "11", dep("org.springframework.boot", "spring-boot-starter-web", null));
    static final String BOOT3 = bootPom("3.2.0", "17", dep("org.springframework.boot", "spring-boot-starter-web", null));

    static Assessment boot2(String... more) {
        String[] files = new String[more.length + 2];
        files[0] = "pom.xml";
        files[1] = BOOT2;
        System.arraycopy(more, 0, files, 2, more.length);
        return Analyzer.analyze(project(files), 21);
    }

    @Test
    void catalogueIsConsistent() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Rule r : Catalog.all()) {
            assertTrue(ids.add(r.id), "duplicate rule id " + r.id);
            assertFalse(r.why.isBlank(), r.id);
            assertFalse(r.fix.isBlank(), r.id);
            assertFalse(r.patterns.isEmpty() && r.id.startsWith("JDK-"), r.id + " has no pattern");
        }
        assertTrue(Catalog.all().size() >= 50, "catalogue size " + Catalog.all().size());
    }

    @Test
    void jakartaMigrationKeepsJavaxPackagesThatStayInTheJdk() {
        Assessment a = boot2("src/main/java/a/A.java", """
                package a;
                import javax.persistence.Entity;
                import javax.servlet.http.HttpServletRequest;
                import javax.transaction.xa.XAResource;
                import javax.annotation.processing.Processor;
                import javax.annotation.Nullable;
                import javax.sql.DataSource;
                import javax.crypto.Cipher;
                import javax.cache.Cache;
                class A {}
                """);
        assertEquals(2, count(a, "BOOT-JAKARTA"));
        assertEquals(Phase.BOOT_3, first(a, "BOOT-JAKARTA").phase);
    }

    @Test
    void springRulesNeedSpringBootTwo() {
        String java = """
                package a;
                import javax.persistence.Entity;
                class A extends org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter {}
                """;
        assertTrue(has(boot2("src/main/java/a/A.java", java), "BOOT-JAKARTA"));
        Assessment onBoot3 = Analyzer.analyze(project("pom.xml", BOOT3, "src/main/java/a/A.java", java), 21);
        assertFalse(has(onBoot3, "BOOT-JAKARTA"));
        Assessment plainJava = Analyzer.analyze(project("src/main/java/a/A.java", java), 21);
        assertFalse(has(plainJava, "BOOT-JAKARTA"), "no Spring Boot, no Jakarta finding");
    }

    @Test
    void securityAdapterAndMatchers() {
        Assessment a = boot2("src/main/java/a/Sec.java", """
                package a;
                import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
                @EnableGlobalMethodSecurity(prePostEnabled = true)
                class Sec extends WebSecurityConfigurerAdapter {
                    protected void configure(HttpSecurity http) throws Exception {
                        http.authorizeRequests().antMatchers("/a").permitAll().mvcMatchers("/b").authenticated();
                    }
                }
                """);
        assertTrue(has(a, "SEC-WEB-SECURITY-ADAPTER"));
        assertEquals(1, count(a, "SEC-REQUEST-MATCHERS"), "one finding per line");
        assertTrue(has(a, "SEC-AUTHORIZE-REQUESTS"));
        assertEquals(Severity.ADVISED, first(a, "SEC-METHOD-SECURITY").severity);
    }

    @Test
    void criteriaOnlyCountsNextToHibernate() {
        Assessment mybatis = boot2("src/main/java/a/Svc.java", """
                package a;
                import com.acme.mapper.OrderExample;
                class Svc { void f(OrderExample example) { example.createCriteria().andIdEqualTo(1L); } }
                """);
        assertFalse(has(mybatis, "HIB-LEGACY-CRITERIA"), "MyBatis Generator's Example.createCriteria is not Hibernate");
        Assessment hibernate = boot2("src/main/java/a/Repo.java", """
                package a;
                import org.hibernate.Session;
                class Repo { Object f(Session s) { return s.createCriteria(Object.class).list(); } }
                """);
        assertTrue(has(hibernate, "HIB-LEGACY-CRITERIA"));
    }

    @Test
    void pagingRepositoryOnlyWithoutCrud() {
        Assessment a = boot2(
                "src/main/java/a/A.java", "package a;\ninterface A extends PagingAndSortingRepository<X, Long> {}\n",
                "src/main/java/a/B.java", "package a;\ninterface B extends PagingAndSortingRepository<X, Long>, CrudRepository<X, Long> {}\n",
                "src/main/java/a/C.java", "package a;\ninterface C extends JpaRepository<X, Long> {}\n");
        assertEquals(1, count(a, "DATA-PAGING-REPOSITORY"));
        assertEquals("src/main/java/a/A.java", first(a, "DATA-PAGING-REPOSITORY").file);
    }

    @Test
    void junitFourMattersOnlyWithoutTheVintageEngine() {
        String test = """
                package a;
                import org.junit.Test;
                public class ATest { @Test public void works() {} }
                """;
        assertTrue(has(boot2("src/test/java/a/ATest.java", test), "TEST-JUNIT4"));
        String withVintage = bootPom("2.7.18", "11", dep("org.junit.vintage", "junit-vintage-engine", null));
        Assessment a = Analyzer.analyze(project("pom.xml", withVintage, "src/test/java/a/ATest.java", test), 21);
        assertFalse(has(a, "TEST-JUNIT4"));
        assertTrue(has(a, "TEST-JUNIT4-VINTAGE"));
    }

    @Test
    void nashornAndJavaEeModulesDependOnTheJavaLevel() {
        String script = "package a;\nclass S { Object e = new javax.script.ScriptEngineManager().getEngineByName(\"js\"); }\n";
        assertTrue(has(boot2("src/main/java/a/S.java", script), "JDK-NASHORN"));
        String jaxb = "package a;\nimport javax.xml.bind.JAXBContext;\nclass J {}\n";
        Assessment java8 = Analyzer.analyze(project("pom.xml", bootPom("2.7.18", "1.8", ""), "src/main/java/a/J.java", jaxb), 21);
        assertTrue(has(java8, "JDK-REMOVED-JAVA-EE"));
        Assessment java11 = Analyzer.analyze(project("pom.xml", bootPom("2.7.18", "11", ""), "src/main/java/a/J.java", jaxb), 21);
        assertFalse(has(java11, "JDK-REMOVED-JAVA-EE"), "on Java 11 the dependency is already there");
    }

    @Test
    void buildToolingVersions() {
        String pom = bootPom("2.7.18", "1.8", String.join("\n",
                dep("org.projectlombok", "lombok", "1.18.20"),
                dep("org.mockito", "mockito-core", "4.11.0"),
                dep("io.springfox", "springfox-boot-starter", "3.0.0"),
                dep("de.codecentric", "spring-boot-admin-starter-client", "2.7.10"),
                dep("org.jolokia", "jolokia-core", null),
                dep("org.springframework.security.oauth", "spring-security-oauth2", "2.5.2.RELEASE")));
        Assessment a = Analyzer.analyze(project("pom.xml", pom), 21);
        assertEquals(Phase.JAVA_17, first(a, "BUILD-LOMBOK").phase);
        assertTrue(has(a, "BUILD-MOCKITO"));
        assertTrue(has(a, "API-SPRINGFOX"));
        assertEquals(2, count(a, "LIB-NO-BOOT3-SUPPORT"), "Spring Boot Admin 2.x and Jolokia");
        assertTrue(has(a, "SEC-LEGACY-OAUTH2"));
        assertTrue(has(a, "BUILD-JAVA-LEVEL-17"));
        Assessment java17 = Analyzer.analyze(project("pom.xml", pom), 17);
        assertFalse(has(java17, "BUILD-MOCKITO"), "Mockito 4 is fine until Java 21");
        assertFalse(has(java17, "BUILD-JAVA-LEVEL-21"));
    }

    @Test
    void projectModulesAreNotThirdPartyLibraries() {
        String parent = """
                <project><groupId>de.codecentric</groupId><artifactId>spring-boot-admin</artifactId><version>2.7.0</version>
                  <packaging>pom</packaging><modules><module>spring-boot-admin-server</module><module>spring-boot-admin-starter-server</module></modules>
                  <parent><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-parent</artifactId><version>2.7.5</version></parent>
                </project>
                """;
        String server = "<project><parent><groupId>de.codecentric</groupId><artifactId>spring-boot-admin</artifactId>"
                + "<version>2.7.0</version></parent><artifactId>spring-boot-admin-server</artifactId></project>";
        String starter = "<project><parent><groupId>de.codecentric</groupId><artifactId>spring-boot-admin</artifactId>"
                + "<version>2.7.0</version></parent><artifactId>spring-boot-admin-starter-server</artifactId><dependencies>"
                + dep("de.codecentric", "spring-boot-admin-server", "2.7.0") + "</dependencies></project>";
        Assessment a = Analyzer.analyze(project("pom.xml", parent, "spring-boot-admin-server/pom.xml", server,
                "spring-boot-admin-starter-server/pom.xml", starter), 21);
        assertFalse(has(a, "LIB-NO-BOOT3-SUPPORT"));
        assertEquals(2, a.waves.size(), "server first, then the starter that depends on it");
    }

    @Test
    void configPropertiesIgnoreYamlParentsAndKnowRenames() {
        Assessment a = boot2("src/main/resources/application.yml", """
                spring:
                  profiles:
                    active: dev
                  redis:
                    host: localhost
                management:
                  metrics:
                    export:
                      prometheus:
                        enabled: true
                ---
                spring:
                  profiles: docker
                """);
        assertEquals(1, count(a, "BOOT-PROPERTIES-2X"), "only the document-level spring.profiles, not spring.profiles.active");
        assertEquals(13, first(a, "BOOT-PROPERTIES-2X").line);
        assertEquals(2, count(a, "BOOT-PROPERTIES-3"));
    }

    @Test
    void runtimeFiles() {
        Assessment a = boot2(
                "Dockerfile", "FROM eclipse-temurin:11-jre\nENV JAVA_OPTS=\"-XX:+UseConcMarkSweepGC -Xmx1g\"\n",
                ".github/workflows/ci.yml", "jobs:\n  b:\n    steps:\n      - uses: actions/setup-java@v4\n        with:\n          java-version: '11'\n",
                "src/main/resources/META-INF/spring.factories",
                "org.springframework.boot.autoconfigure.EnableAutoConfiguration=a.B,a.C\n");
        assertEquals(1, count(a, "RUN-IMAGE"));
        assertEquals(1, count(a, "RUN-JVM-FLAGS"));
        assertEquals(1, count(a, "RUN-CI"));
        assertTrue(has(a, "BOOT-AUTOCONFIG-REGISTRATION"));
        Assessment modern = boot2("Dockerfile", "FROM eclipse-temurin:21-jre\n");
        assertFalse(has(modern, "RUN-IMAGE"));
    }

    @Test
    void gradleScriptsBesideTheBuildFileAreRead() {
        Assessment a = Analyzer.analyze(project(
                "settings.gradle", "include 'app'\n",
                "build.gradle", "plugins { id 'org.springframework.boot' version '2.7.10' apply false }\n",
                "app/build.gradle", "apply from: 'dependencies.gradle'\nsourceCompatibility = '17'\n",
                "app/dependencies.gradle", "dependencies {\n    implementation 'io.springfox:springfox-boot-starter:3.0.0'\n}\n"), 21);
        assertEquals("app/dependencies.gradle", first(a, "API-SPRINGFOX").file);
        assertEquals(2, first(a, "API-SPRINGFOX").line);
    }
}
