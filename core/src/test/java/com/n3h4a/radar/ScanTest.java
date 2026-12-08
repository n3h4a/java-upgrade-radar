package com.n3h4a.radar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.n3h4a.radar.model.Dep;
import com.n3h4a.radar.model.Module;
import com.n3h4a.radar.model.Version;
import com.n3h4a.radar.scan.ConfigFile;
import com.n3h4a.radar.scan.GradleReader;
import com.n3h4a.radar.scan.JavaSource;
import com.n3h4a.radar.scan.ParseException;
import com.n3h4a.radar.scan.PomReader;

class ScanTest {

    @Test
    void lexerSkipsCommentsStringsAndTextBlocks() {
        JavaSource src = new JavaSource("src/main/java/a/A.java", """
                package a;
                import javax.servlet.Filter; // javax.persistence.Entity in a comment
                import static org.junit.Assert.assertEquals;
                /* import javax.validation.Valid; */
                class A {
                    String s = "javax.inject.Inject";
                    String t = \"""
                        javax.annotation.PostConstruct
                        \""";
                    char c = '"';
                    Object o = javax.sql.DataSource.class;
                }
                """);
        List<String> names = src.names.stream().map(n -> n.text).collect(Collectors.toList());
        assertTrue(names.contains("javax.servlet.Filter"));
        assertTrue(names.contains("org.junit.Assert.assertEquals"));
        assertTrue(names.contains("javax.sql.DataSource.class") || names.contains("javax.sql.DataSource"));
        assertFalse(names.stream().anyMatch(n -> n.startsWith("javax.persistence") || n.startsWith("javax.validation")
                || n.startsWith("javax.inject") || n.startsWith("javax.annotation")), names.toString());
        assertEquals(2, src.names.get(0).line);
        assertFalse(src.isTest());
        assertTrue(new JavaSource("src/test/java/a/ATest.java", "class ATest {}").isTest());
    }

    @Test
    void versionsCompareLikeMaven() {
        assertTrue(Version.older("2.7.18", "3.0.0"));
        assertTrue(Version.older("3.0.0-RC1", "3.0.0"));
        assertTrue(Version.older("1.18.22", "1.18.30"));
        assertFalse(Version.older("2.3.12.RELEASE", "2.3.4.RELEASE"));
        assertEquals(8, Version.javaFeature("1.8"));
        assertEquals(17, Version.javaFeature("JavaVersion.VERSION_17"));
        assertEquals(11, Version.javaFeature("11"));
        assertEquals(2, Version.major("2.7.3"));
        assertFalse(Version.known("${spring.version}"));
    }

    @Test
    void pomReaderResolvesPropertiesAndRemembersWhereVersionsAreDeclared() throws ParseException {
        Module parent = PomReader.read("pom.xml", """
                <project>
                  <groupId>com.acme</groupId><artifactId>parent</artifactId><version>1</version>
                  <packaging>pom</packaging>
                  <modules><module>app</module></modules>
                  <properties>
                    <java.version>11</java.version>
                    <spring-boot.version>2.6.4</spring-boot.version>
                    <cloud.version>2021.0.1</cloud.version>
                  </properties>
                </project>
                """);
        Module app = PomReader.read("app/pom.xml", """
                <project>
                  <parent><groupId>com.acme</groupId><artifactId>parent</artifactId><version>1</version></parent>
                  <artifactId>app</artifactId>
                  <dependencyManagement><dependencies>
                    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-dependencies</artifactId>
                      <version>${spring-boot.version}</version><type>pom</type><scope>import</scope></dependency>
                    <dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-dependencies</artifactId>
                      <version>${cloud.version}</version><type>pom</type><scope>import</scope></dependency>
                  </dependencies></dependencyManagement>
                  <dependencies>
                    <dependency><groupId>org.projectlombok</groupId><artifactId>lombok</artifactId><version>1.18.20</version></dependency>
                  </dependencies>
                </project>
                """);
        PomReader.resolve(app, List.of(parent));
        assertEquals("2.6.4", app.bootVersion);
        assertEquals("pom.xml", app.bootVersionFile);
        assertEquals(7, app.bootVersionLine);
        assertEquals("2021.0.1", app.springCloudVersion);
        assertEquals("pom.xml", app.springCloudFile);
        assertEquals(11, app.javaVersion);
        assertEquals(0, app.javaVersionLine, "inherited, so declared in the parent");
        assertEquals(List.of("app"), parent.childModules);
        Dep lombok = app.dependencies.stream().filter(d -> d.artifact.equals("lombok")).findFirst().orElseThrow();
        assertEquals("1.18.20", lombok.version);
        assertEquals(11, lombok.line);
    }

    @Test
    void pomReaderRejectsDoctypes() {
        assertThrows(ParseException.class, () -> PomReader.read("pom.xml",
                "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><project>&e;</project>"));
    }

    @Test
    void gradleReaderReadsPluginsDependenciesAndJavaLevel() throws ParseException {
        Module m = GradleReader.read("build.gradle", """
                plugins {
                    id 'java'
                    id 'org.springframework.boot' version '2.5.6'
                }
                ext {
                    springCloudVersion = '2020.0.4'
                }
                sourceCompatibility = '1.8'
                dependencies {
                    implementation 'org.springframework.boot:spring-boot-starter-web'
                    implementation "io.springfox:springfox-boot-starter:3.0.0"
                    compileOnly group: 'org.projectlombok', name: 'lombok', version: '1.18.16'
                    implementation project(':common')
                }
                dependencyManagement {
                    imports {
                        mavenBom "org.springframework.cloud:spring-cloud-dependencies:${springCloudVersion}"
                    }
                }
                """, Map.of());
        assertEquals("2.5.6", m.bootVersion);
        assertEquals(3, m.bootVersionLine);
        assertEquals(8, m.javaVersion);
        assertEquals(8, m.javaVersionLine);
        assertTrue(m.hasDependency("io.springfox", "springfox-boot-starter"));
        assertTrue(m.dependencies.stream().anyMatch(d -> d.artifact.equals("lombok") && "1.18.16".equals(d.version)));
        assertEquals("2020.0.4", m.springCloudVersion);
        assertTrue(m.internalDeps.contains("common"));
    }

    @Test
    void gradleKotlinDsl() throws ParseException {
        Module m = GradleReader.read("build.gradle.kts", """
                plugins {
                    id("org.springframework.boot") version "2.7.5"
                    kotlin("jvm") version "1.7.20"
                }
                java { toolchain { languageVersion.set(JavaLanguageVersion.of(11)) } }
                dependencies {
                    implementation("org.springframework.boot:spring-boot-starter-webflux")
                    testImplementation("org.mockito:mockito-core:4.8.0")
                }
                """, Map.of());
        assertEquals("2.7.5", m.bootVersion);
        assertEquals(11, m.javaVersion);
        assertTrue(m.dependencies.stream().anyMatch(d -> d.artifact.equals("mockito-core") && "4.8.0".equals(d.version)));
        assertEquals("8.4", GradleReader.wrapperVersion(
                "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.4-bin.zip\n"));
    }

    @Test
    void configFilesFlattenYamlAndProperties() {
        ConfigFile yml = new ConfigFile("src/main/resources/application.yml", """
                spring:
                  redis:
                    host: localhost # comment
                  profiles:
                    active: dev
                list:
                  - a
                  - b
                ---
                spring:
                  profiles: docker
                """);
        Map<String, Integer> keys = yml.entries.stream().collect(Collectors.toMap(e -> e.key, e -> e.line, (x, y) -> x));
        assertEquals(3, keys.get("spring.redis.host"));
        assertEquals(5, keys.get("spring.profiles.active"));
        assertEquals("localhost", yml.entries.stream().filter(e -> e.key.equals("spring.redis.host")).findFirst()
                .orElseThrow().value);
        assertTrue(yml.entries.stream().anyMatch(e -> e.key.equals("spring.profiles") && e.value.equals("docker")));

        ConfigFile props = new ConfigFile("application-prod.properties", "# c\nserver.port=8080\nlogging.file: x.log\n");
        assertEquals(List.of("server.port", "logging.file"), props.entries.stream().map(e -> e.key).toList());
        assertTrue(ConfigFile.isConfig("src/main/resources/bootstrap.yaml"));
        assertFalse(ConfigFile.isConfig("src/main/resources/logback.xml"));
        assertNull(null);
    }
}
