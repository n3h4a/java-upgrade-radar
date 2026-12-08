package com.n3h4a.radar.model;

/** A dependency or build plugin as declared in a build file. The version may be null (managed elsewhere). */
public final class Dep {
    public final String group;
    public final String artifact;
    public String version;
    public final String scope;
    public final String file;
    public final int line;
    /** True when declared inside dependencyManagement / a platform BOM import rather than used directly. */
    public final boolean managed;

    public Dep(String group, String artifact, String version, String scope, String file, int line, boolean managed) {
        this.group = group == null ? "" : group;
        this.artifact = artifact == null ? "" : artifact;
        this.version = version;
        this.scope = scope;
        this.file = file;
        this.line = line;
        this.managed = managed;
    }

    public String coordinate() {
        return group + ":" + artifact + (version == null ? "" : ":" + version);
    }
}
