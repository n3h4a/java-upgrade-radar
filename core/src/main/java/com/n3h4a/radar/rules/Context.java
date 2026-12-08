package com.n3h4a.radar.rules;

/** Facts about the project (or the module a file belongs to) that change what a code pattern means. */
public final class Context {
    /** The Java level the file's module compiles for today, or -1 if unknown. */
    public int javaVersion = -1;
    /** Spring Boot version of the file's module today, or null. */
    public String bootVersion;
    /** True if the project uses Spring Boot anywhere. */
    public boolean springBoot;
    /** True if junit-vintage-engine is declared, so JUnit 4 tests keep running on JUnit 5. */
    public boolean vintageEngine;
    /** Target Java feature version (17 or 21). */
    public int targetJava = 21;
    /** True if any controller binds @PathVariable / @RequestParam (they rely on parameter names). */
    public boolean usesSpringMvcParams;
    /** artifactIds built by this repository itself; dependencies on them are never third-party findings. */
    public java.util.Set<String> projectArtifacts = new java.util.HashSet<>();
}
