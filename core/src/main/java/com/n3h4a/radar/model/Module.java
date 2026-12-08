package com.n3h4a.radar.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One build module (a Maven pom.xml or a Gradle build script) and what it declares. */
public final class Module {

    public enum Build { MAVEN, GRADLE }

    public final Build build;
    /** The build file's path, e.g. "orders/pom.xml". */
    public final String file;
    /** The module directory, "" for the root. */
    public final String dir;
    public String groupId;
    public String artifactId;
    public String version;
    public String packaging = "jar";
    public String parentGroupId;
    public String parentArtifactId;
    public String parentVersion;
    public String parentRelativePath;
    public final Map<String, String> properties = new LinkedHashMap<>();
    public final List<Dep> dependencies = new ArrayList<>();
    public final List<Dep> plugins = new ArrayList<>();
    public final List<String> childModules = new ArrayList<>();
    /** Declared Java level (release / target / toolchain), or -1. */
    public int javaVersion = -1;
    public int javaVersionLine;
    /** Spring Boot version from the parent, a BOM import or the Gradle plugin, or null. */
    public String bootVersion;
    public int bootVersionLine;
    public String springCloudVersion;
    public int springCloudLine;
    /** Where the Boot / Cloud version is written, when that is a property in another pom (null = this module's file). */
    public String bootVersionFile;
    public String bootVersionEvidence;
    public String springCloudFile;
    public String springCloudEvidence;
    /** Line of each property in this module's own build file. */
    public final java.util.Map<String, Integer> propertyLines = new java.util.HashMap<>();
    /** Gradle wrapper version, for Gradle builds, or null. */
    public String gradleVersion;
    public boolean compilerParameters;
    /** Modules (by artifactId) this module depends on, inside the same repository. */
    public final List<String> internalDeps = new ArrayList<>();

    public Module(Build build, String file) {
        this.build = build;
        this.file = file;
        int slash = file.lastIndexOf('/');
        this.dir = slash < 0 ? "" : file.substring(0, slash);
    }

    public String name() {
        if (artifactId != null && !artifactId.isEmpty()) {
            return artifactId;
        }
        return dir.isEmpty() ? "(root)" : dir.substring(dir.lastIndexOf('/') + 1);
    }

    public boolean hasDependency(String group, String artifactPrefix) {
        for (Dep d : dependencies) {
            if (d.group.equals(group) && d.artifact.startsWith(artifactPrefix)) {
                return true;
            }
        }
        return false;
    }

    public boolean usesBootParent() {
        return "org.springframework.boot".equals(parentGroupId) && "spring-boot-starter-parent".equals(parentArtifactId);
    }
}
