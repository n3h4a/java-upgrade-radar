package com.n3h4a.radar.model;

/**
 * The order to upgrade in. This is the path Spring's own migration guide recommends: get onto the latest 2.7
 * and Java 17 first, so the jump to Spring Boot 3 only has to deal with what Boot 3 itself changes.
 */
public enum Phase {
    JAVA_17("1. Build and run on Java 17",
            "Build plugins, test libraries, JVM flags, removed JDK APIs, CI and container images. Still on Spring Boot 2."),
    BOOT_2_7("2. Latest Spring Boot 2.7, deprecations cleared",
            "Everything Boot 3 removes was already deprecated in 2.7, and 2.7 accepts the new style, so it can be fixed here with the app still running."),
    BOOT_3("3. Spring Boot 3 and Jakarta EE",
            "javax to jakarta, Spring Framework 6, Spring Security 6, Hibernate 6, Spring Cloud 2022+, and the libraries that never moved to Jakarta."),
    JAVA_21("4. Java 21",
            "Tooling that needs a newer version for Java 21, and APIs deprecated since Java 17."),
    CLEANUP("5. Afterwards",
            "Deprecated but still working. Worth scheduling, not worth delaying the upgrade for.");

    public final String title;
    public final String description;

    Phase(String title, String description) {
        this.title = title;
        this.description = description;
    }
}
