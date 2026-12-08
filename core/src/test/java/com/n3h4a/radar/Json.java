package com.n3h4a.radar;

/** A strict JSON syntax checker for the tests (RFC 8259), so the reports are known to parse in a browser. */
final class Json {

    private final String s;
    private int i;

    Json(String s) {
        this.s = s;
    }

    void validate() {
        ws();
        value();
        ws();
        if (i != s.length()) {
            fail("trailing text");
        }
    }

    private void value() {
        if (i >= s.length()) {
            fail("unexpected end");
        }
        char c = s.charAt(i);
        switch (c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> literal("true");
            case 'f' -> literal("false");
            case 'n' -> literal("null");
            default -> number();
        }
    }

    private void object() {
        i++;
        ws();
        if (peek('}')) {
            i++;
            return;
        }
        while (true) {
            ws();
            string();
            ws();
            expect(':');
            ws();
            value();
            ws();
            if (peek(',')) {
                i++;
            } else {
                expect('}');
                return;
            }
        }
    }

    private void array() {
        i++;
        ws();
        if (peek(']')) {
            i++;
            return;
        }
        while (true) {
            ws();
            value();
            ws();
            if (peek(',')) {
                i++;
            } else {
                expect(']');
                return;
            }
        }
    }

    private void string() {
        expect('"');
        while (i < s.length() && s.charAt(i) != '"') {
            char c = s.charAt(i++);
            if (c < 0x20) {
                fail("control character in string");
            }
            if (c == '\\') {
                char e = s.charAt(i++);
                if (e == 'u') {
                    for (int k = 0; k < 4; k++) {
                        if (Character.digit(s.charAt(i++), 16) < 0) {
                            fail("bad unicode escape");
                        }
                    }
                } else if ("\"\\/bfnrt".indexOf(e) < 0) {
                    fail("bad escape \\" + e);
                }
            }
        }
        expect('"');
    }

    private void number() {
        int start = i;
        if (peek('-')) {
            i++;
        }
        while (i < s.length() && "0123456789.eE+-".indexOf(s.charAt(i)) >= 0) {
            i++;
        }
        String n = s.substring(start, i);
        if (!n.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) {
            fail("bad number '" + n + "'");
        }
    }

    private void literal(String word) {
        if (!s.startsWith(word, i)) {
            fail("expected " + word);
        }
        i += word.length();
    }

    private void ws() {
        while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) {
            i++;
        }
    }

    private boolean peek(char c) {
        return i < s.length() && s.charAt(i) == c;
    }

    private void expect(char c) {
        if (!peek(c)) {
            fail("expected '" + c + "'");
        }
        i++;
    }

    private void fail(String why) {
        int from = Math.max(0, i - 40);
        throw new AssertionError("invalid JSON at " + i + ": " + why + " near: " + s.substring(from, Math.min(s.length(), i + 40)));
    }
}
