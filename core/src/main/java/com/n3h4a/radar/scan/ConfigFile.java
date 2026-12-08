package com.n3h4a.radar.scan;

import java.util.ArrayList;
import java.util.List;

/**
 * A Spring configuration file (application*.properties or application*.yml) as a flat list of dotted keys with
 * the line each is on. YAML is flattened by indentation, which is all Spring configuration needs.
 */
public final class ConfigFile {

    public static final class Entry {
        public final String key;
        public final String value;
        public final int line;

        Entry(String key, String value, int line) {
            this.key = key;
            this.value = value;
            this.line = line;
        }
    }

    public final String path;
    public final List<Entry> entries = new ArrayList<>();

    public ConfigFile(String path, String text) {
        this.path = path;
        if (path.endsWith(".yml") || path.endsWith(".yaml")) {
            yaml(text);
        } else {
            properties(text);
        }
    }

    public static boolean isConfig(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        boolean springName = name.startsWith("application") || name.startsWith("bootstrap");
        return springName && (name.endsWith(".properties") || name.endsWith(".yml") || name.endsWith(".yaml"));
    }

    private void properties(String text) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].trim();
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("!")) {
                continue;
            }
            int sep = -1;
            for (int k = 0; k < l.length(); k++) {
                char c = l.charAt(k);
                if (c == '=' || c == ':') {
                    sep = k;
                    break;
                }
            }
            String key = sep < 0 ? l : l.substring(0, sep).trim();
            String value = sep < 0 ? "" : l.substring(sep + 1).trim();
            entries.add(new Entry(key, value, i + 1));
            while (l.endsWith("\\") && i + 1 < lines.length) {
                l = lines[++i].trim();
            }
        }
    }

    private void yaml(String text) {
        String[] lines = text.split("\n", -1);
        List<Integer> indents = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        boolean inBlockScalar = false;
        int blockIndent = 0;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i].replace("\t", "  ");
            String t = raw.trim();
            int indent = 0;
            while (indent < raw.length() && raw.charAt(indent) == ' ') {
                indent++;
            }
            if (inBlockScalar) {
                if (t.isEmpty() || indent > blockIndent) {
                    continue;
                }
                inBlockScalar = false;
            }
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            if (t.equals("---")) {
                indents.clear();
                keys.clear();
                continue;
            }
            if (t.startsWith("- ") || t.equals("-")) {
                continue; // list items: Spring keys of interest are never inside lists
            }
            int colon = keyColon(t);
            if (colon <= 0) {
                continue;
            }
            while (!indents.isEmpty() && indents.get(indents.size() - 1) >= indent) {
                indents.remove(indents.size() - 1);
                keys.remove(keys.size() - 1);
            }
            String key = unquote(t.substring(0, colon).trim());
            String value = t.substring(colon + 1).trim();
            int hash = value.indexOf(" #");
            if (hash >= 0) {
                value = value.substring(0, hash).trim();
            }
            StringBuilder full = new StringBuilder();
            for (String k : keys) {
                full.append(k).append('.');
            }
            full.append(key);
            if (value.isEmpty()) {
                indents.add(indent);
                keys.add(key);
                entries.add(new Entry(full.toString(), "", i + 1));
            } else {
                entries.add(new Entry(full.toString(), unquote(value), i + 1));
                if (value.equals("|") || value.equals(">") || value.startsWith("|-") || value.startsWith(">-")) {
                    inBlockScalar = true;
                    blockIndent = indent;
                }
            }
        }
    }

    private static int keyColon(String t) {
        boolean quoted = false;
        char q = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (quoted) {
                if (c == q) {
                    quoted = false;
                }
            } else if (c == '"' || c == '\'') {
                quoted = true;
                q = c;
            } else if (c == ':' && (i + 1 == t.length() || t.charAt(i + 1) == ' ')) {
                return i;
            }
        }
        return -1;
    }

    private static String unquote(String s) {
        if (s.length() >= 2 && (s.charAt(0) == '"' || s.charAt(0) == '\'') && s.charAt(s.length() - 1) == s.charAt(0)) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }
}
