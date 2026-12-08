package com.n3h4a.radar.model;

/** Compares dotted version strings the way build tools write them: 2.7.18, 1.8, 17, 3.0.0-M1, 2022.0.4, Hoxton.SR12. */
public final class Version {

    private Version() {
    }

    /** True when the text is a concrete version (not a ${property} or a range). */
    public static boolean known(String v) {
        return v != null && !v.isEmpty() && Character.isDigit(v.charAt(0)) && v.indexOf('$') < 0
                && v.indexOf('[') < 0 && v.indexOf('(') < 0;
    }

    /** Negative, zero or positive as a is older, equal or newer than b. Unknown versions compare as equal. */
    public static int compare(String a, String b) {
        if (!known(a) || !known(b)) {
            return 0;
        }
        int[] x = parts(a);
        int[] y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0;
            int q = i < y.length ? y[i] : 0;
            if (p != q) {
                return p < q ? -1 : 1;
            }
        }
        boolean preA = preRelease(a);
        boolean preB = preRelease(b);
        return preA == preB ? 0 : preA ? -1 : 1;
    }

    public static boolean older(String a, String b) {
        return known(a) && compare(a, b) < 0;
    }

    /** The leading number: 2 for 2.7.18, 8 for 1.8, 17 for 17.0.2. */
    public static int major(String v) {
        if (!known(v)) {
            return -1;
        }
        int[] p = parts(v);
        return p.length > 1 && p[0] == 1 ? p[1] : p[0];
    }

    /** Java versions are written 1.8, 8, 11, "17": normalise to the feature number, or -1. */
    public static int javaFeature(String v) {
        if (v == null) {
            return -1;
        }
        String t = v.trim();
        if (t.startsWith("JavaVersion.VERSION_")) {
            t = t.substring("JavaVersion.VERSION_".length()).replace('_', '.');
        }
        if (t.startsWith("JavaLanguageVersion.of(")) {
            t = t.substring("JavaLanguageVersion.of(".length());
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isDigit(c) || c == '.') {
                b.append(c);
            } else if (b.length() > 0) {
                break;
            }
        }
        return major(b.toString());
    }

    static int[] parts(String v) {
        int[] out = new int[4];
        int n = 0;
        int cur = -1;
        for (int i = 0; i < v.length() && n < 4; i++) {
            char c = v.charAt(i);
            if (Character.isDigit(c)) {
                cur = (cur < 0 ? 0 : cur * 10) + (c - '0');
                if (cur > 100_000) {
                    cur = 100_000;
                }
            } else {
                if (cur >= 0) {
                    out[n++] = cur;
                    cur = -1;
                }
                if (c != '.') {
                    break;
                }
            }
        }
        if (cur >= 0 && n < 4) {
            out[n++] = cur;
        }
        int[] r = new int[Math.max(n, 1)];
        System.arraycopy(out, 0, r, 0, r.length);
        return r;
    }

    private static boolean preRelease(String v) {
        String u = v.toUpperCase();
        return u.contains("-M") || u.contains("-RC") || u.contains("SNAPSHOT") || u.contains(".M")
                || u.contains(".RC") || u.contains("-ALPHA") || u.contains("-BETA");
    }
}
