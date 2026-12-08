package com.n3h4a.radar.scan;

import java.util.ArrayList;
import java.util.List;

/**
 * A Java (or Kotlin/Groovy, close enough for this purpose) file turned into tokens. Comments are dropped and
 * string literals become single tokens, so a rule matching {@code antMatchers(} never fires on a comment that
 * happens to mention it. Text blocks and char literals are handled.
 */
public final class JavaSource {

    public enum Kind { IDENT, STRING, NUMBER, PUNCT }

    public static final class Token {
        public final Kind kind;
        public final String text;
        public final int line;

        Token(Kind kind, String text, int line) {
            this.kind = kind;
            this.text = text;
            this.line = line;
        }

        public boolean is(String s) {
            return text.equals(s) && kind != Kind.STRING;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    /** A dotted name as written in the code (an import, a fully qualified type, a.b.c call chain head). */
    public static final class Name {
        public final String text;
        public final int line;
        public final boolean isImport;

        Name(String text, int line, boolean isImport) {
            this.text = text;
            this.line = line;
            this.isImport = isImport;
        }
    }

    public final String path;
    public final List<Token> tokens = new ArrayList<>();
    public final List<Name> names = new ArrayList<>();
    private final String[] lines;

    public JavaSource(String path, String text) {
        this.path = path;
        this.lines = text.split("\n", -1);
        lex(text);
        collectNames();
    }

    public int lineCount() {
        return lines.length;
    }

    public String lineText(int line) {
        return line >= 1 && line <= lines.length ? lines[line - 1].trim() : "";
    }

    public boolean isTest() {
        String p = path.replace('\\', '/');
        return p.contains("/src/test/") || p.startsWith("src/test/") || p.contains("/test/java/")
                || p.contains("/src/integrationTest/") || p.contains("/src/it/");
    }

    public Token at(int i) {
        return i >= 0 && i < tokens.size() ? tokens.get(i) : null;
    }

    public boolean is(int i, String s) {
        Token t = at(i);
        return t != null && t.is(s);
    }

    private void lex(String s) {
        int i = 0;
        int line = 1;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\n') {
                line++;
                i++;
            } else if (c == ' ' || c == '\t' || c == '\r' || c == '\f') {
                i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                i += 2;
                while (i < n && !(s.charAt(i) == '*' && i + 1 < n && s.charAt(i + 1) == '/')) {
                    if (s.charAt(i) == '\n') {
                        line++;
                    }
                    i++;
                }
                i += 2;
            } else if (c == '"' && i + 2 < n && s.charAt(i + 1) == '"' && s.charAt(i + 2) == '"') {
                int start = line;
                int j = i + 3;
                StringBuilder b = new StringBuilder();
                while (j < n && !(s.charAt(j) == '"' && j + 2 < n && s.charAt(j + 1) == '"' && s.charAt(j + 2) == '"')) {
                    if (s.charAt(j) == '\\' && j + 1 < n) {
                        b.append(s.charAt(j + 1));
                        j += 2;
                        continue;
                    }
                    if (s.charAt(j) == '\n') {
                        line++;
                    }
                    b.append(s.charAt(j++));
                }
                tokens.add(new Token(Kind.STRING, b.toString(), start));
                i = j + 3;
            } else if (c == '"' || c == '\'') {
                int j = i + 1;
                StringBuilder b = new StringBuilder();
                while (j < n && s.charAt(j) != c && s.charAt(j) != '\n') {
                    if (s.charAt(j) == '\\' && j + 1 < n) {
                        b.append(s.charAt(j + 1));
                        j += 2;
                        continue;
                    }
                    b.append(s.charAt(j++));
                }
                tokens.add(new Token(Kind.STRING, b.toString(), line));
                i = j + 1;
            } else if (Character.isJavaIdentifierStart(c)) {
                int j = i + 1;
                while (j < n && Character.isJavaIdentifierPart(s.charAt(j))) {
                    j++;
                }
                tokens.add(new Token(Kind.IDENT, s.substring(i, j), line));
                i = j;
            } else if (Character.isDigit(c)) {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_'
                        || (s.charAt(j) == '.' && j + 1 < n && Character.isDigit(s.charAt(j + 1))))) {
                    j++;
                }
                tokens.add(new Token(Kind.NUMBER, s.substring(i, j), line));
                i = j;
            } else {
                tokens.add(new Token(Kind.PUNCT, String.valueOf(c), line));
                i++;
            }
        }
    }

    private void collectNames() {
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.kind != Kind.IDENT || (i > 0 && tokens.get(i - 1).is("."))) {
                continue;
            }
            boolean isImport = i > 0 && (tokens.get(i - 1).is("import")
                    || (tokens.get(i - 1).is("static") && i > 1 && tokens.get(i - 2).is("import")));
            StringBuilder b = new StringBuilder(t.text);
            int j = i + 1;
            while (j + 1 < tokens.size() && tokens.get(j).is(".")
                    && (tokens.get(j + 1).kind == Kind.IDENT || tokens.get(j + 1).is("*"))) {
                b.append('.').append(tokens.get(j + 1).text);
                j += 2;
            }
            if (j > i + 1) {
                names.add(new Name(b.toString(), t.line, isImport));
            }
        }
    }
}
