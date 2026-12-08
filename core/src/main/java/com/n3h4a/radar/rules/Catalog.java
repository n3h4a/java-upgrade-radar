package com.n3h4a.radar.rules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.n3h4a.radar.model.Phase;
import com.n3h4a.radar.model.Severity;

/**
 * Every rule the radar knows. Sources: the Spring Boot 3.0 Migration Guide, the Spring Framework 6 and Spring
 * Security 6 "what's new / migration" pages, the Hibernate 6.0 migration guide, JDK release notes (removed APIs
 * and JVM options in 9-21), and the Java versions each build tool added support for.
 *
 * <p>Code patterns ({@link JavaChecks}):
 * <ul>
 * <li>{@code pkg:a.b} a dotted name (import or fully qualified use) equal to or under a.b</li>
 * <li>{@code call:name} a method call {@code .name(}</li>
 * <li>{@code new:Type} a constructor call {@code new Type(}</li>
 * <li>{@code anno:Name} an annotation {@code @Name}</li>
 * <li>{@code attr:Name.attr} an annotation {@code @Name(... attr = ...)}</li>
 * <li>{@code extends:Type} a class that extends or implements Type</li>
 * <li>{@code decl:name} a method declared as {@code void name()}</li>
 * <li>{@code type:Name} the type name used anywhere in code</li>
 * <li>{@code custom:...} a check written out in JavaChecks</li>
 * </ul>
 */
public final class Catalog {

    static final String JAKARTA = "org.openrewrite.java.migrate.jakarta.JavaxMigrationToJakarta";
    static final String BOOT3 = "org.openrewrite.java.spring.boot3.UpgradeSpringBoot_3_0";
    static final String JAVA17 = "org.openrewrite.java.migrate.UpgradeToJava17";
    static final String JAVA21 = "org.openrewrite.java.migrate.UpgradeToJava21";
    static final String SECURITY6 = "org.openrewrite.java.spring.security6.UpgradeSpringSecurity_6_0";
    static final String JUNIT5 = "org.openrewrite.java.testing.junit5.JUnit4to5Migration";
    static final String BOOT_PROPS = "org.openrewrite.java.spring.boot3.SpringBootProperties_3_0";

    private static final List<Rule> ALL = new ArrayList<>();

    private static Rule add(Rule r) {
        ALL.add(r);
        return r;
    }

    // ---------------------------------------------------------------------------------- Java 17: JDK

    public static final Rule JDK_REMOVED_JAVA_EE = add(new Rule("JDK-REMOVED-JAVA-EE", "JDK", Phase.JAVA_17,
            Severity.BLOCKER, "Java EE modules removed from the JDK",
            "JAXB, JAX-WS, JavaBeans Activation and the common annotations were removed from the JDK in Java 11. "
                    + "Code using them compiles on Java 8 only because the JDK used to ship them.",
            "Add the API and an implementation as dependencies (on Spring Boot 3, the jakarta.* versions).", null,
            2, 3, 0.5).match("custom:removed-java-ee"));

    public static final Rule JDK_CORBA = add(new Rule("JDK-CORBA", "JDK", Phase.JAVA_17, Severity.BLOCKER,
            "CORBA removed from the JDK",
            "The org.omg CORBA packages and javax.rmi.CORBA were removed in Java 11 with no replacement in the JDK.",
            "Replace the remote calls (REST or gRPC), or bring in a standalone ORB such as GlassFish CORBA.", null,
            8, 60, 5).match("pkg:org.omg", "pkg:javax.rmi.CORBA"));

    public static final Rule JDK_REMOVED_API = add(new Rule("JDK-REMOVED-API", "JDK", Phase.JAVA_17, Severity.BLOCKER,
            "JDK API removed between Java 9 and 21",
            "These classes no longer exist: Pack200 (removed in 14), java.security.acl (14), RMI activation (17), "
                    + "java.lang.Compiler (21), sun.misc.BASE64Encoder/Decoder (9).",
            "Use the replacement: java.util.Base64, java.security.Policy/your own ACL model, plain RMI, or drop the call.",
            JAVA17, 0, 15, 5).match("pkg:java.util.jar.Pack200", "pkg:java.security.acl", "pkg:java.rmi.activation",
                    "pkg:java.lang.Compiler", "pkg:sun.misc.BASE64Encoder", "pkg:sun.misc.BASE64Decoder",
                    "pkg:sun.misc.CharacterEncoder", "pkg:sun.misc.CharacterDecoder"));

    public static final Rule JDK_INTERNAL_API = add(new Rule("JDK-INTERNAL-API", "JDK", Phase.JAVA_17,
            Severity.BLOCKER, "JDK internal API (strongly encapsulated since Java 17)",
            "Java 16 turned on strong encapsulation and Java 17 removed --illegal-access, so code that uses "
                    + "sun.* / com.sun.* internals fails to compile or throws IllegalAccessError at runtime.",
            "Use the supported API (e.g. java.security, javax.net.ssl, java.lang.invoke) or, as a stopgap, "
                    + "--add-exports/--add-opens for the exact package.", null,
            1, 30, 5).match("pkg:sun.security", "pkg:sun.net", "pkg:sun.reflect", "pkg:sun.nio", "pkg:sun.util",
                    "pkg:sun.awt", "pkg:sun.font", "pkg:com.sun.org.apache", "pkg:com.sun.image.codec",
                    "pkg:com.sun.net.ssl", "pkg:com.sun.crypto.provider", "pkg:jdk.internal",
                    "pkg:com.sun.jndi.ldap", "pkg:sun.misc.Signal", "pkg:sun.misc.Cleaner", "pkg:sun.misc.Launcher",
                    "pkg:sun.misc.URLClassPath", "pkg:sun.misc.VM"));

    public static final Rule JDK_UNSAFE = add(new Rule("JDK-UNSAFE", "JDK", Phase.CLEANUP, Severity.ADVISED,
            "sun.misc.Unsafe",
            "Still reachable through the jdk.unsupported module, but its memory-access methods are deprecated for "
                    + "removal (JEP 471) and print warnings on newer JDKs.",
            "Move to VarHandle (Java 9) or the Foreign Function & Memory API (Java 22).", null,
            0, 30, 5).match("pkg:sun.misc.Unsafe"));

    public static final Rule JDK_NASHORN = add(new Rule("JDK-NASHORN", "JDK", Phase.JAVA_17, Severity.BLOCKER,
            "Nashorn JavaScript engine removed",
            "Nashorn was removed in Java 15. getEngineByName(\"nashorn\"/\"javascript\") returns null on Java 17, "
                    + "which fails at runtime, not at compile time.",
            "Add org.openjdk.nashorn:nashorn-core as a dependency, or move the scripts to GraalJS.", null,
            3, 20, 5).match("pkg:jdk.nashorn", "custom:script-engine"));

    public static final Rule JDK_SECURITY_MANAGER = add(new Rule("JDK-SECURITY-MANAGER", "JDK", Phase.CLEANUP,
            Severity.ADVISED, "Security Manager",
            "Deprecated for removal in Java 17 (JEP 411) and permanently disabled in Java 24: "
                    + "System.setSecurityManager throws UnsupportedOperationException there.",
            "Remove the Security Manager and enforce the policy another way (container, OS, code review).", null,
            2, 30, 5).match("call:setSecurityManager", "call:getSecurityManager"));

    public static final Rule JDK_FINALIZE = add(new Rule("JDK-FINALIZE", "JDK", Phase.CLEANUP, Severity.ADVISED,
            "Finalization",
            "finalize() is deprecated for removal (JEP 421). Finalizers run late or never and slow the GC.",
            "Use try-with-resources, or java.lang.ref.Cleaner for native resources.", null,
            0, 20, 10).match("decl:finalize", "call:runFinalization"));

    public static final Rule JDK_BOXED_CONSTRUCTORS = add(new Rule("JDK-BOXED-CONSTRUCTORS", "JDK", Phase.CLEANUP,
            Severity.ADVISED, "new Integer(...) and other wrapper constructors",
            "Deprecated for removal since Java 16 (JEP 390); they also defeat the value cache.",
            "Integer.valueOf(...) and friends, or autoboxing.", JAVA17, 0, 1, 0.5)
            .match("new:Integer", "new:Long", "new:Double", "new:Float", "new:Short", "new:Byte", "new:Character",
                    "new:Boolean"));

    public static final Rule JDK_DEPRECATED_21 = add(new Rule("JDK-DEPRECATED-21", "JDK", Phase.JAVA_21,
            Severity.ADVISED, "Constructors deprecated in Java 19-20",
            "new Locale(...) is deprecated since Java 19 and new URL(...) since Java 20; both warn on every build.",
            "Locale.of(...) and URI.create(...).toURL().", null, 0, 2, 1).match("new:Locale", "new:URL"));

    // ---------------------------------------------------------------------------------- build and runtime

    public static final Rule BUILD_JAVA_LEVEL_17 = add(new Rule("BUILD-JAVA-LEVEL-17", "Build", Phase.JAVA_17,
            Severity.REQUIRED, "Java level below 17",
            "Spring Boot 3 needs Java 17 as the minimum, both to compile and to run.",
            "Set maven.compiler.release / java.version (Maven) or the toolchain (Gradle) to 17, then 21.", JAVA17,
            1, 5, 0));

    public static final Rule BUILD_JAVA_LEVEL_21 = add(new Rule("BUILD-JAVA-LEVEL-21", "Build", Phase.JAVA_21,
            Severity.REQUIRED, "Java level below 21",
            "The target is Java 21, the current long-term-support release.",
            "Raise the release / toolchain to 21.", JAVA21, 1, 5, 0));

    public static final Rule BUILD_LOMBOK = add(new Rule("BUILD-LOMBOK", "Build", Phase.JAVA_17, Severity.BLOCKER,
            "Lombok too old for the new JDK",
            "Lombok hooks into javac internals. Versions before 1.18.22 fail on Java 17 and before 1.18.30 fail on "
                    + "Java 21, with errors such as \"cannot access com.sun.tools.javac.processing\".",
            "Upgrade Lombok (or drop the explicit version and let Spring Boot manage it).", null, 1, 0, 0));

    public static final Rule BUILD_JACOCO = add(new Rule("BUILD-JACOCO", "Build", Phase.JAVA_17, Severity.BLOCKER,
            "JaCoCo too old for the new JDK",
            "JaCoCo instruments class files and needs to understand their version: 0.8.7 added Java 17, 0.8.11 Java 21. "
                    + "Older agents crash the test run.",
            "Upgrade the jacoco plugin / toolVersion.", null, 0.5, 0, 0));

    public static final Rule BUILD_MOCKITO = add(new Rule("BUILD-MOCKITO", "Build", Phase.JAVA_21, Severity.REQUIRED,
            "Mockito / Byte Buddy too old for Java 21",
            "Mockito generates classes with Byte Buddy; versions that predate Java 21 refuse to mock classes compiled "
                    + "for it (\"Java 21 (65) is not supported\").",
            "Mockito 5 (Byte Buddy 1.14+), or remove the pinned version so Spring Boot manages it.", null,
            1, 0, 0));

    public static final Rule BUILD_COMPILER_PLUGIN = add(new Rule("BUILD-COMPILER-PLUGIN", "Build", Phase.JAVA_17,
            Severity.REQUIRED, "maven-compiler-plugin too old",
            "Versions before 3.8 do not handle the release flag and newer javac options reliably.",
            "Upgrade to 3.13 (or let the Spring Boot parent manage it).", null, 0.5, 0, 0));

    public static final Rule BUILD_GRADLE = add(new Rule("BUILD-GRADLE", "Build", Phase.JAVA_17, Severity.BLOCKER,
            "Gradle wrapper too old",
            "Gradle runs on the JDK: it needs 7.3 for Java 17 and 8.5 for Java 21. The Spring Boot 3 plugin needs "
                    + "Gradle 7.5 or later (7.6.4 / 8.4 for Boot 3.4+).",
            "./gradlew wrapper --gradle-version 8.10 (and fix the deprecations it reports).", null, 3, 0, 0));

    public static final Rule BUILD_POWERMOCK = add(new Rule("BUILD-POWERMOCK", "Testing", Phase.JAVA_17,
            Severity.BLOCKER, "PowerMock",
            "PowerMock rewrites bytecode with an old Javassist and relies on deep reflection into the JDK; it is "
                    + "unmaintained and does not work on Java 17.",
            "Rewrite those tests with Mockito (mockStatic / mockConstruction from Mockito 3.4+) or refactor the code "
                    + "under test.", null, 4, 45, 2).match("pkg:org.powermock"));

    public static final Rule RUN_IMAGE = add(new Rule("RUN-IMAGE", "Runtime", Phase.JAVA_17, Severity.REQUIRED,
            "Container image on an old JDK",
            "The app is built and shipped in an image with an older Java. The new bytecode will not run there "
                    + "(UnsupportedClassVersionError).",
            "Move to eclipse-temurin:21-jre (or your approved Java 21 base image).", null, 0.5, 15, 0));

    public static final Rule RUN_CI = add(new Rule("RUN-CI", "Runtime", Phase.JAVA_17, Severity.REQUIRED,
            "CI pipeline builds on an old JDK",
            "The pipeline still installs or runs an older Java, so the upgraded build fails there first.",
            "Set the JDK in the pipeline to 21 (keep a matrix entry on the old one only while both are supported).",
            null, 0.5, 10, 0));

    public static final Rule RUN_JVM_FLAGS = add(new Rule("RUN-JVM-FLAGS", "Runtime", Phase.JAVA_17,
            Severity.BLOCKER, "JVM option removed",
            "The JVM refuses to start with an unrecognised -XX option. CMS and ParNew were removed in Java 14 and 10, "
                    + "and the old GC-logging flags in Java 9 (replaced by -Xlog:gc*).",
            "Remove the flag; for GC logs use -Xlog:gc*:file=gc.log:time,uptime; for low pauses use G1 (the default) or ZGC.",
            null, 0.5, 15, 2));

    // ---------------------------------------------------------------------------------- Spring Boot 2.7

    public static final Rule BOOT_TO_2_7 = add(new Rule("BOOT-TO-2.7", "Spring Boot", Phase.BOOT_2_7,
            Severity.REQUIRED, "Spring Boot older than 2.7",
            "Spring's migration guide says to move to the latest 2.7 first: it deprecates everything 3.0 removes, so the "
                    + "compiler and the properties migrator show what to fix while the app still runs.",
            "Upgrade one minor version at a time (2.5, 2.6, 2.7), reading each release's notes.",
            "org.openrewrite.java.spring.boot2.UpgradeSpringBoot_2_7", 2, 0, 240).perProject());

    public static final Rule BOOT_AUTOCONFIG = add(new Rule("BOOT-AUTOCONFIG-REGISTRATION", "Spring Boot",
            Phase.BOOT_2_7, Severity.BLOCKER, "Auto-configuration registered in spring.factories",
            "Spring Boot 3 no longer reads auto-configurations from META-INF/spring.factories. They are silently "
                    + "skipped: the app starts, but the beans are missing.",
            "List the classes in META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports "
                    + "(supported since 2.7) and annotate them with @AutoConfiguration.", BOOT3, 0.5, 15, 2));

    public static final Rule BOOT_LOCAL_SERVER_PORT = add(new Rule("BOOT-LOCAL-SERVER-PORT", "Testing",
            Phase.BOOT_2_7, Severity.REQUIRED, "@LocalServerPort moved",
            "@LocalServerPort and @LocalManagementPort moved to org.springframework.boot.test.web.server in 2.7 and the "
                    + "old ones were removed in 3.0.", "Change the import.", BOOT3, 0, 2, 0.5)
            .match("pkg:org.springframework.boot.web.server.LocalServerPort",
                    "pkg:org.springframework.boot.web.server.LocalManagementPort",
                    "pkg:org.springframework.boot.context.embedded.LocalServerPort",
                    "pkg:org.springframework.boot.actuate.autoconfigure.web.server.LocalManagementPort"));

    public static final Rule BOOT_PROPERTIES_2X = add(new Rule("BOOT-PROPERTIES-2X", "Configuration", Phase.BOOT_2_7,
            Severity.REQUIRED, "Configuration property deprecated in 2.x, removed in 3.0",
            "Spring Boot ignores keys it no longer knows. The app starts, but the setting silently stops applying, "
                    + "e.g. schema scripts no longer run or the log file moves.",
            "Rename the key; adding spring-boot-properties-migrator for one run lists every one at startup.",
            BOOT_PROPS, 0.5, 5, 2));

    public static final Rule SEC_ADAPTER = add(new Rule("SEC-WEB-SECURITY-ADAPTER", "Spring Security", Phase.BOOT_2_7,
            Severity.BLOCKER, "WebSecurityConfigurerAdapter",
            "Deprecated in Spring Security 5.7 and removed in 6.0. Security configuration is the code you least want "
                    + "to get subtly wrong in a migration.",
            "Expose a SecurityFilterChain @Bean (and a UserDetailsService / AuthenticationManager bean if configure("
                    + "AuthenticationManagerBuilder) was overridden). Cover it with security tests before changing it.",
            SECURITY6, 2, 120, 0).match("extends:WebSecurityConfigurerAdapter", "extends:WebSecurityConfigurer",
                    "extends:GlobalAuthenticationConfigurerAdapter"));

    public static final Rule TEST_JUNIT4 = add(new Rule("TEST-JUNIT4", "Testing", Phase.BOOT_2_7, Severity.REQUIRED,
            "JUnit 4 tests without the vintage engine",
            "spring-boot-starter-test dropped the JUnit Vintage engine in 2.4. Without it, JUnit 4 tests are not "
                    + "discovered: the build is green because they no longer run.",
            "Migrate them to JUnit 5 (mostly mechanical), or add junit-vintage-engine as a stopgap.", JUNIT5,
            1, 5, 0.5).match("custom:junit4"));

    public static final Rule TEST_JUNIT4_VINTAGE = add(new Rule("TEST-JUNIT4-VINTAGE", "Testing", Phase.CLEANUP,
            Severity.ADVISED, "JUnit 4 tests (running on the vintage engine)",
            "They still run, but JUnit 4 is in maintenance only and mixes badly with Spring's JUnit 5 extensions.",
            "Migrate to JUnit 5.", JUNIT5, 0, 5, 0.5).match("custom:junit4-vintage"));

    // ---------------------------------------------------------------------------------- Spring Boot 3

    public static final Rule BOOT_TO_3 = add(new Rule("BOOT-TO-3", "Spring Boot", Phase.BOOT_3, Severity.REQUIRED,
            "Spring Boot 2.x",
            "Open-source support for Spring Boot 2.x ended in November 2023, so it no longer gets free security "
                    + "fixes.",
            "Move to the latest Spring Boot 3.x.", BOOT3, 8, 0, 0));

    public static final Rule BOOT_JAKARTA = add(new Rule("BOOT-JAKARTA", "Jakarta EE", Phase.BOOT_3,
            Severity.REQUIRED, "javax.* to jakarta.*",
            "Spring Boot 3 is built on Jakarta EE 9+, where javax.persistence, javax.servlet, javax.validation and the "
                    + "rest were renamed to jakarta.*. Mixed namespaces compile but fail at runtime (entities not found, "
                    + "validation not applied).",
            "Rename the packages everywhere at once, and switch javax.* dependencies to their jakarta.* artifacts.",
            JAKARTA, 2, 2, 0.3).match("pkg:javax.persistence", "pkg:javax.servlet", "pkg:javax.validation",
                    "pkg:javax.transaction", "pkg:javax.annotation", "pkg:javax.inject", "pkg:javax.ws.rs",
                    "pkg:javax.mail", "pkg:javax.websocket", "pkg:javax.jms", "pkg:javax.xml.bind", "pkg:javax.activation",
                    "pkg:javax.xml.ws", "pkg:javax.jws", "pkg:javax.xml.soap", "pkg:javax.el", "pkg:javax.faces",
                    "pkg:javax.ejb", "pkg:javax.json", "pkg:javax.batch", "pkg:javax.enterprise", "pkg:javax.interceptor",
                    "pkg:javax.security.enterprise", "pkg:javax.resource")
            .except("pkg:javax.transaction.xa", "pkg:javax.annotation.processing", "pkg:javax.annotation.Nullable",
                    "pkg:javax.annotation.Nonnull", "pkg:javax.annotation.CheckForNull",
                    "pkg:javax.annotation.ParametersAreNonnullByDefault", "pkg:javax.annotation.CheckReturnValue",
                    "pkg:javax.annotation.Nonnegative", "pkg:javax.annotation.concurrent", "pkg:javax.annotation.meta",
                    "pkg:javax.annotation.RegEx", "pkg:javax.annotation.Syntax", "pkg:javax.annotation.MatchesPattern",
                    "pkg:javax.annotation.WillClose", "pkg:javax.annotation.WillNotClose",
                    "pkg:javax.annotation.OverridingMethodsMustInvokeSuper", "pkg:javax.annotation.PropertyKey",
                    "pkg:javax.annotation.Untainted", "pkg:javax.annotation.Detainted", "pkg:javax.annotation.Tainted"));

    public static final Rule BOOT_JAKARTA_DEPS = add(new Rule("BOOT-JAKARTA-DEPS", "Jakarta EE", Phase.BOOT_3,
            Severity.REQUIRED, "javax.* dependency",
            "A javax-era artifact on the classpath next to its jakarta replacement compiles, then fails at runtime with "
                    + "the wrong annotation or servlet API.",
            "Use the jakarta.* artifact (jakarta.servlet-api, jakarta.persistence-api, jakarta.validation-api, ...) "
                    + "or drop it when a Spring Boot starter brings it in.", JAKARTA, 0.5, 0, 3));

    public static final Rule BOOT_PROPERTIES_3 = add(new Rule("BOOT-PROPERTIES-3", "Configuration", Phase.BOOT_3,
            Severity.REQUIRED, "Configuration property renamed or removed in 3.0",
            "Unknown keys are ignored, so the setting silently stops applying: Redis connects to localhost, metrics stop "
                    + "exporting, the header size limit falls back to 8 KB.",
            "Rename the key (spring-boot-properties-migrator reports them at startup).", BOOT_PROPS, 0.5, 5, 2));

    public static final Rule BOOT_CONSTRUCTOR_BINDING = add(new Rule("BOOT-CONSTRUCTOR-BINDING", "Spring Boot",
            Phase.BOOT_3, Severity.REQUIRED, "@ConstructorBinding moved",
            "Moved to org.springframework.boot.context.properties.bind and no longer needed on a class with a single "
                    + "constructor.", "Delete it, or change the import if there are several constructors.", BOOT3,
            0, 3, 1).match("pkg:org.springframework.boot.context.properties.ConstructorBinding"));

    public static final Rule BOOT_HTTP_TRACE = add(new Rule("BOOT-HTTP-TRACE", "Actuator", Phase.BOOT_3,
            Severity.REQUIRED, "Actuator HTTP trace renamed",
            "HttpTraceRepository and the httptrace endpoint became HttpExchangeRepository and httpexchanges.",
            "Use the new types and endpoint name; update any dashboards that call /actuator/httptrace.", BOOT3,
            0.5, 15, 3).match("pkg:org.springframework.boot.actuate.trace.http",
                    "pkg:org.springframework.boot.actuate.autoconfigure.trace.http", "type:HttpTraceRepository",
                    "type:InMemoryHttpTraceRepository"));

    public static final Rule SF_REMOVED = add(new Rule("SF-REMOVED-API", "Spring Framework", Phase.BOOT_3,
            Severity.BLOCKER, "Spring Framework API removed in 6.0",
            "Removed in Spring Framework 6: Commons FileUpload support, HTTP Invoker and RMI remoting, AsyncRestTemplate, "
                    + "Netty 4 request factory, SocketUtils, Tiles 3 views, Ehcache 2 cache manager.",
            "StandardServletMultipartResolver, REST/gRPC instead of remoting, WebClient, a free port from the test "
                    + "framework, Thymeleaf/JSP, JCache (Ehcache 3).", null, 1, 45, 5)
            .match("type:CommonsMultipartResolver", "pkg:org.springframework.remoting",
                    "pkg:org.springframework.http.client.AbstractClientHttpResponse", "type:AsyncRestTemplate",
                    "type:Netty4ClientHttpRequestFactory", "pkg:org.springframework.util.SocketUtils",
                    "type:SocketUtils", "pkg:org.springframework.web.servlet.view.tiles3",
                    "pkg:org.springframework.cache.ehcache", "pkg:org.springframework.web.servlet.view.document",
                    "type:HttpInvokerProxyFactoryBean", "type:HttpInvokerServiceExporter"));

    public static final Rule SF_HTTP_STATUS = add(new Rule("SF-HTTP-STATUS-CODE", "Spring Framework", Phase.BOOT_3,
            Severity.BLOCKER, "HttpStatus became HttpStatusCode",
            "getStatusCode() now returns HttpStatusCode, and ResponseEntityExceptionHandler methods take HttpStatusCode, "
                    + "so assignments to HttpStatus and @Override methods no longer compile.",
            "Use HttpStatusCode (or HttpStatus.valueOf(code.value()) where the enum is really needed).", BOOT3,
            0, 10, 3).match("custom:http-status"));

    public static final Rule SEC_MATCHERS = add(new Rule("SEC-REQUEST-MATCHERS", "Spring Security", Phase.BOOT_3,
            Severity.BLOCKER, "antMatchers / mvcMatchers / regexMatchers",
            "Removed in Spring Security 6.0.",
            "requestMatchers(...), which picks MVC or Ant matching for you. Re-test the rules: a pattern that used to "
                    + "match may not, and a security rule that silently stops matching is an open door.",
            SECURITY6, 1, 20, 3).match("call:antMatchers", "call:mvcMatchers", "call:regexMatchers"));

    public static final Rule SEC_AUTHORIZE_REQUESTS = add(new Rule("SEC-AUTHORIZE-REQUESTS", "Spring Security",
            Phase.BOOT_3, Severity.ADVISED, "authorizeRequests()",
            "Deprecated in Spring Security 6. Its replacement, authorizeHttpRequests, also applies to every dispatch "
                    + "type (errors, forwards), so pages that used to be reachable may now need a rule.",
            "authorizeHttpRequests(...), and permit the error dispatch if needed.", SECURITY6, 0, 10, 2)
            .match("call:authorizeRequests"));

    public static final Rule SEC_METHOD_SECURITY = add(new Rule("SEC-METHOD-SECURITY", "Spring Security",
            Phase.BOOT_3, Severity.ADVISED, "@EnableGlobalMethodSecurity",
            "Deprecated in Spring Security 5.6 in favour of @EnableMethodSecurity, where prePostEnabled defaults to true.",
            "@EnableMethodSecurity.", SECURITY6, 0, 5, 1).match("anno:EnableGlobalMethodSecurity",
                    "extends:GlobalMethodSecurityConfiguration"));

    public static final Rule HIB_TYPE = add(new Rule("HIB-TYPE-ANNOTATIONS", "Hibernate", Phase.BOOT_3,
            Severity.BLOCKER, "@Type(type = ...) and @TypeDef",
            "Hibernate 6 removed string-named types: @Type takes a class and @TypeDef is gone. Typical for JSON, enum and "
                    + "array columns.",
            "@JdbcTypeCode(SqlTypes.JSON) for JSON, @Type(MyType.class) for custom types, or Hypersistence Utils.", null,
            1, 30, 10).match("attr:Type.type", "anno:TypeDef", "anno:TypeDefs", "pkg:org.hibernate.annotations.TypeDef"));

    public static final Rule HIB_CRITERIA = add(new Rule("HIB-LEGACY-CRITERIA", "Hibernate", Phase.BOOT_3,
            Severity.BLOCKER, "Legacy Hibernate Criteria API",
            "org.hibernate.Criteria and org.hibernate.criterion were removed in Hibernate 6.",
            "Rewrite the queries with the JPA Criteria API or JPQL.", null, 2, 60, 10)
            .match("pkg:org.hibernate.criterion", "pkg:org.hibernate.Criteria", "custom:hibernate-criteria"));

    public static final Rule HIB_DEPS = add(new Rule("HIB-DEPENDENCIES", "Hibernate", Phase.BOOT_3, Severity.REQUIRED,
            "Hibernate 5 artifacts",
            "Hibernate 6 moved to org.hibernate.orm and dropped hibernate-entitymanager; a pinned 5.x version also "
                    + "overrides the Hibernate 6 that Spring Boot 3 expects. hibernate-types-5x is built for Hibernate 5.",
            "org.hibernate.orm:hibernate-core managed by Spring Boot; io.hypersistence:hypersistence-utils-hibernate-6x.",
            null, 2, 0, 0));

    public static final Rule CLOUD_VERSION = add(new Rule("CLOUD-RELEASE-TRAIN", "Spring Cloud", Phase.BOOT_3,
            Severity.REQUIRED, "Spring Cloud release train older than 2022.0",
            "Each Spring Cloud release train supports one Spring Boot generation; Boot 3 needs 2022.0 (Kilburn) or later.",
            "Move the spring-cloud-dependencies BOM to the train that matches your Boot version.", null, 4, 0, 0));

    public static final Rule CLOUD_REMOVED = add(new Rule("CLOUD-REMOVED", "Spring Cloud", Phase.BOOT_3,
            Severity.BLOCKER, "Spring Cloud Sleuth or Netflix OSS",
            "Sleuth has no Boot 3 version (tracing moved to Micrometer Tracing); Hystrix, Ribbon and Zuul were removed "
                    + "from Spring Cloud in 2020.0.",
            "Micrometer Tracing; Resilience4j via Spring Cloud CircuitBreaker; Spring Cloud LoadBalancer; Spring Cloud "
                    + "Gateway.", null, 6, 30, 5).match("pkg:org.springframework.cloud.sleuth", "pkg:com.netflix.hystrix",
                    "pkg:com.netflix.zuul", "pkg:com.netflix.loadbalancer", "pkg:org.springframework.cloud.netflix.zuul",
                    "pkg:org.springframework.cloud.netflix.hystrix", "pkg:org.springframework.cloud.netflix.ribbon",
                    "anno:EnableCircuitBreaker", "anno:EnableHystrix", "anno:EnableZuulProxy", "anno:HystrixCommand",
                    "anno:RibbonClient"));

    public static final Rule CLOUD_EUREKA_ANNOTATION = add(new Rule("CLOUD-ENABLE-EUREKA-CLIENT", "Spring Cloud",
            Phase.BOOT_3, Severity.REQUIRED, "@EnableEurekaClient",
            "Removed in Spring Cloud Netflix 4 (2022.0); the client registers automatically when it is on the classpath.",
            "Delete the annotation.", BOOT3, 0, 2, 0).match("anno:EnableEurekaClient",
                    "pkg:org.springframework.cloud.netflix.eureka.EnableEurekaClient"));

    public static final Rule API_SPRINGFOX = add(new Rule("API-SPRINGFOX", "API docs", Phase.BOOT_3, Severity.BLOCKER,
            "Springfox (Swagger 2)",
            "Springfox is unmaintained and fails to start on Spring Boot 2.6+ / 3 (path matching and Jakarta changes).",
            "springdoc-openapi 2.x (springdoc-openapi-starter-webmvc-ui), and swagger v3 annotations.", null, 4, 15, 2)
            .match("pkg:springfox.documentation", "anno:EnableSwagger2", "anno:EnableSwagger2WebMvc"));

    public static final Rule API_SWAGGER2_ANNOTATIONS = add(new Rule("API-SWAGGER2-ANNOTATIONS", "API docs",
            Phase.BOOT_3, Severity.REQUIRED, "Swagger 2 annotations (io.swagger.annotations)",
            "springdoc reads only the OpenAPI 3 annotations, so @Api / @ApiOperation / @ApiModelProperty documentation "
                    + "disappears from the generated spec.",
            "@Tag, @Operation, @Schema, @Parameter (io.swagger.v3.oas.annotations).", null, 0, 5, 1)
            .match("pkg:io.swagger.annotations", "pkg:io.swagger.models"));

    public static final Rule BATCH_5 = add(new Rule("BATCH-5", "Spring Batch", Phase.BOOT_3, Severity.REQUIRED,
            "Spring Batch 5 changes",
            "Boot 3 brings Spring Batch 5. JobBuilderFactory and StepBuilderFactory are deprecated (removed in 5.2) in "
                    + "favour of new JobBuilder(name, jobRepository) and StepBuilder(name, jobRepository) with an explicit "
                    + "transaction manager; @EnableBatchProcessing now switches off Boot's batch auto-configuration; and the "
                    + "metadata tables changed, so an existing batch database needs the 5.0 migration script.",
            "Build jobs and steps with JobBuilder / StepBuilder, pass the PlatformTransactionManager to chunk() and "
                    + "tasklet(), drop @EnableBatchProcessing unless you mean to opt out, and run the schema migration.",
            null, 4, 30, 5).match("pkg:org.springframework.batch.core.configuration.annotation.JobBuilderFactory",
                    "pkg:org.springframework.batch.core.configuration.annotation.StepBuilderFactory",
                    "anno:EnableBatchProcessing"));

    public static final Rule DATA_PAGING_REPOSITORY = add(new Rule("DATA-PAGING-REPOSITORY", "Spring Data", Phase.BOOT_3,
            Severity.REQUIRED, "PagingAndSortingRepository no longer extends CrudRepository",
            "In Spring Data 3 the sorting repositories stopped extending CrudRepository, so a repository that only extends "
                    + "PagingAndSortingRepository loses save, findById, delete and the other CRUD methods.",
            "Also extend CrudRepository (or ListCrudRepository), or use JpaRepository.", null, 0, 10, 2)
            .match("custom:paging-repository"));

    public static final Rule DATA_ELASTICSEARCH = add(new Rule("DATA-ELASTICSEARCH-CLIENT", "Spring Data", Phase.BOOT_3,
            Severity.BLOCKER, "Old Elasticsearch client in Spring Data Elasticsearch",
            "Boot 3 brings Spring Data Elasticsearch 5, built on the new Elasticsearch Java client. ElasticsearchRestTemplate "
                    + "and NativeSearchQuery belong to the old RestHighLevelClient support, which Boot no longer configures, "
                    + "and the org.elasticsearch query and aggregation builders come from that old client.",
            "ElasticsearchTemplate with NativeQuery, and the co.elastic.clients query DSL for queries and aggregations.",
            null, 4, 60, 5).match("pkg:org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate",
                    "pkg:org.springframework.data.elasticsearch.core.query.NativeSearchQuery",
                    "pkg:org.springframework.data.elasticsearch.core.query.NativeSearchQueryBuilder",
                    "pkg:org.springframework.data.elasticsearch.client.RestClients",
                    "pkg:org.elasticsearch.index.query", "pkg:org.elasticsearch.search"));

    public static final Rule LIB_REMOVED_SUPPORT = add(new Rule("LIB-NO-BOOT3-SUPPORT", "Libraries", Phase.BOOT_3,
            Severity.REQUIRED, "Library that needs a Boot 3 replacement",
            "These artifacts have no Jakarta / Boot 3 version: Ehcache 2, springdoc 1.x, thymeleaf-extras-springsecurity5, "
                    + "the Elasticsearch RestHighLevelClient, Apache HttpClient 4 for RestTemplate, Jolokia 1, the Keycloak "
                    + "adapters; and Boot integrations such as Spring Boot Admin, MyBatis, Resilience4j, Druid and Knife4j "
                    + "need their Boot 3 line.",
            "Ehcache 3 via JCache, springdoc 2, thymeleaf-extras-springsecurity6, the new Elasticsearch Java client, "
                    + "HttpClient 5.", null, 3, 20, 5).match("pkg:net.sf.ehcache",
                    "pkg:org.elasticsearch.client.RestHighLevelClient", "custom:httpclient4-resttemplate"));

    public static final Rule SEC_LEGACY_OAUTH = add(new Rule("SEC-LEGACY-OAUTH2", "Spring Security", Phase.BOOT_3,
            Severity.BLOCKER, "Legacy Spring Security OAuth project",
            "spring-security-oauth2 (AuthorizationServerConfigurerAdapter, @EnableResourceServer, TokenStore...) reached end "
                    + "of life in 2022 and has no Boot 3 / Jakarta release.",
            "Resource servers and clients move to Spring Security's built-in OAuth2 support; an authorization server moves "
                    + "to Spring Authorization Server or an external identity provider. This is a redesign, not a rename.",
            null, 16, 90, 10).match("pkg:org.springframework.security.oauth2.provider",
                    "pkg:org.springframework.security.oauth2.config.annotation",
                    "pkg:org.springframework.security.oauth2.common"));

    public static final Rule TEST_MOCKITO_MATCHERS = add(new Rule("TEST-MOCKITO-REMOVED", "Testing", Phase.BOOT_3,
            Severity.BLOCKER, "Mockito API removed in Mockito 3+",
            "org.mockito.Matchers and org.mockito.runners were removed; Spring Boot 3 brings Mockito 4/5.",
            "org.mockito.ArgumentMatchers and org.mockito.junit.MockitoJUnitRunner.", BOOT3, 0, 2, 0.5)
            .match("pkg:org.mockito.Matchers", "pkg:org.mockito.runners"));

    public static final Rule SF_TRAILING_SLASH = add(new Rule("SF-TRAILING-SLASH", "Spring Framework", Phase.BOOT_3,
            Severity.ADVISED, "Trailing-slash matching is off by default",
            "In Spring Framework 6, GET /orders/ no longer matches @GetMapping(\"/orders\"). Clients or proxies that add "
                    + "a slash start getting 404s.",
            "Decide per API: fix the callers, or add the slash variant explicitly. A URL rewrite filter is the stopgap.",
            null, 2, 0, 0));

    public static final Rule SF_PARAMETER_NAMES = add(new Rule("SF-PARAMETER-NAMES", "Spring Framework", Phase.BOOT_3,
            Severity.ADVISED, "Compiler does not keep parameter names",
            "Spring 6.1 no longer reads parameter names from debug info, so @PathVariable / @RequestParam without an "
                    + "explicit name fail at runtime unless the code is compiled with -parameters. The Spring Boot "
                    + "parent and Gradle plugin add it; a build that does not use them must add it itself.",
            "Add -parameters to the compiler arguments.", null, 0.5, 0, 0));

    public static final Rule SF_BASE64 = add(new Rule("SF-BASE64-UTILS", "Spring Framework", Phase.CLEANUP,
            Severity.ADVISED, "Base64Utils", "Deprecated in Spring Framework 6.0.5.", "java.util.Base64.", null,
            0, 2, 0.5).match("pkg:org.springframework.util.Base64Utils", "type:Base64Utils"));

    private Catalog() {
    }

    public static List<Rule> all() {
        return Collections.unmodifiableList(ALL);
    }

    public static Rule byId(String id) {
        for (Rule r : ALL) {
            if (r.id.equals(id)) {
                return r;
            }
        }
        return null;
    }
}
