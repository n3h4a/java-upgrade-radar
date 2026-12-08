package com.n3h4a.radar.model;

/** How much a finding matters for the upgrade. */
public enum Severity {
    /** Will not compile, will not start, or silently stops working after the upgrade. */
    BLOCKER("Blocker", "Breaks the build or the running app"),
    /** Has to change for the upgrade, but the change is mechanical or well understood. */
    REQUIRED("Required", "Must change; usually mechanical"),
    /** Deprecated or changes behaviour; worth doing in the same pass but does not stop the upgrade. */
    ADVISED("Advised", "Deprecated or behaviour change");

    public final String label;
    public final String meaning;

    Severity(String label, String meaning) {
        this.label = label;
        this.meaning = meaning;
    }
}
