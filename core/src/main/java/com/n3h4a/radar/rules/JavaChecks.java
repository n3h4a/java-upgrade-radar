package com.n3h4a.radar.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.model.Version;
import com.n3h4a.radar.scan.JavaSource;
import com.n3h4a.radar.scan.JavaSource.Name;
import com.n3h4a.radar.scan.JavaSource.Token;

/** Runs the code rules over one source file. At most one finding per rule per line. */
public final class JavaChecks {

    private static final Set<String> JUNIT4_MARKERS = new HashSet<>();
    private static final Set<String> SCRIPT_ENGINES = new HashSet<>();

    static {
        for (String s : new String[] {"org.junit.Test", "org.junit.Before", "org.junit.After", "org.junit.BeforeClass",
            "org.junit.AfterClass", "org.junit.Ignore", "org.junit.Rule", "org.junit.ClassRule", "org.junit.runner.RunWith",
            "org.junit.Assert", "org.junit.*", "org.junit.Assume"}) {
            JUNIT4_MARKERS.add(s);
        }
        for (String s : new String[] {"nashorn", "javascript", "js", "ecmascript", "rhino"}) {
            SCRIPT_ENGINES.add(s);
        }
    }

    private JavaChecks() {
    }

    public static List<Finding> check(JavaSource src, Context ctx, String module) {
        List<Finding> out = new ArrayList<>();
        for (Rule r : Catalog.all()) {
            if (r.patterns.isEmpty()) {
                continue;
            }
            Rule rule = r;
            Set<Integer> lines = new HashSet<>();
            for (String p : r.patterns) {
                int colon = p.indexOf(':');
                String kind = p.substring(0, colon);
                String arg = p.substring(colon + 1);
                switch (kind) {
                    case "pkg" -> names(src, arg, r, lines);
                    case "call" -> call(src, arg, lines);
                    case "new" -> constructor(src, arg, lines);
                    case "anno" -> annotation(src, arg, lines);
                    case "attr" -> attribute(src, arg, lines);
                    case "extends" -> supertype(src, arg, lines);
                    case "decl" -> declaration(src, arg, lines);
                    case "type" -> type(src, arg, lines);
                    case "custom" -> {
                        Rule chosen = custom(src, arg, ctx, lines);
                        if (chosen != null) {
                            rule = chosen;
                        }
                    }
                    default -> throw new IllegalStateException("Unknown pattern " + p);
                }
            }
            if (lines.isEmpty() || !applies(rule, ctx)) {
                continue;
            }
            List<Integer> sorted = new ArrayList<>(lines);
            java.util.Collections.sort(sorted);
            for (int line : sorted) {
                out.add(new Finding(rule, src.path, line, src.lineText(line), null, module));
            }
        }
        return out;
    }

    /** Spring and Jakarta rules only apply to Spring Boot projects that are not on Boot 3 yet. */
    static boolean applies(Rule r, Context ctx) {
        if (r.phase == com.n3h4a.radar.model.Phase.JAVA_21 && ctx.targetJava < 21) {
            return false;
        }
        if (!springRule(r)) {
            return true;
        }
        return ctx.springBoot && (!Version.known(ctx.bootVersion) || Version.major(ctx.bootVersion) < 3);
    }

    static boolean springRule(Rule r) {
        String a = r.area;
        return a.startsWith("Spring") || a.equals("Jakarta EE") || a.equals("Hibernate") || a.equals("Actuator")
                || a.equals("API docs") || a.equals("Libraries") || a.equals("Configuration")
                || r == Catalog.BOOT_LOCAL_SERVER_PORT;
    }

    // ------------------------------------------------------------------------------------------------

    private static void names(JavaSource src, String prefix, Rule r, Set<Integer> lines) {
        for (Name n : src.names) {
            if (under(n.text, prefix) && !excluded(n.text, r)) {
                lines.add(n.line);
            }
        }
    }

    static boolean under(String name, String prefix) {
        return name.equals(prefix) || name.startsWith(prefix + ".");
    }

    private static boolean excluded(String name, Rule r) {
        for (String e : r.excludes) {
            if (under(name, e.substring(e.indexOf(':') + 1))) {
                return true;
            }
        }
        return false;
    }

    private static void call(JavaSource src, String name, Set<Integer> lines) {
        for (int i = 0; i + 2 < src.tokens.size(); i++) {
            if (src.is(i, ".") && src.is(i + 1, name) && src.is(i + 2, "(")) {
                lines.add(src.tokens.get(i + 1).line);
            }
        }
    }

    private static void constructor(JavaSource src, String type, Set<Integer> lines) {
        for (int i = 0; i + 2 < src.tokens.size(); i++) {
            if (src.is(i, "new")) {
                int j = i + 1;
                if (src.is(j, "java") && src.is(j + 1, ".")) {
                    while (j + 2 < src.tokens.size() && src.is(j + 1, ".")) {
                        j += 2;
                    }
                }
                if (src.is(j, type) && src.is(j + 1, "(")) {
                    lines.add(src.tokens.get(i).line);
                }
            }
        }
    }

    private static void annotation(JavaSource src, String name, Set<Integer> lines) {
        for (int i = 0; i + 1 < src.tokens.size(); i++) {
            if (src.is(i, "@") && !src.is(i + 1, "interface")) {
                int j = i + 1;
                while (src.is(j + 1, ".")) {
                    j += 2;
                }
                if (src.is(j, name)) {
                    lines.add(src.tokens.get(i).line);
                }
            }
        }
    }

    private static void attribute(JavaSource src, String arg, Set<Integer> lines) {
        String name = arg.substring(0, arg.indexOf('.'));
        String attr = arg.substring(arg.indexOf('.') + 1);
        for (int i = 0; i + 3 < src.tokens.size(); i++) {
            if (src.is(i, "@") && src.is(i + 1, name) && src.is(i + 2, "(")) {
                int depth = 0;
                for (int j = i + 2; j < src.tokens.size(); j++) {
                    Token t = src.tokens.get(j);
                    if (t.is("(")) {
                        depth++;
                    } else if (t.is(")")) {
                        if (--depth == 0) {
                            break;
                        }
                    } else if (depth == 1 && t.is(attr) && src.is(j + 1, "=")) {
                        lines.add(src.tokens.get(i).line);
                        break;
                    }
                }
            }
        }
    }

    private static void supertype(JavaSource src, String type, Set<Integer> lines) {
        for (int i = 0; i < src.tokens.size(); i++) {
            if (src.is(i, "extends") || src.is(i, "implements")) {
                int depth = 0;
                for (int j = i + 1; j < src.tokens.size(); j++) {
                    Token t = src.tokens.get(j);
                    if (t.is("<")) {
                        depth++;
                    } else if (t.is(">")) {
                        depth--;
                    } else if (t.is("{") || t.is(";") || t.is("(")) {
                        break;
                    } else if (depth == 0 && t.is(type) && !src.is(j + 1, ".")) {
                        lines.add(t.line);
                    }
                }
            }
        }
    }

    private static void declaration(JavaSource src, String name, Set<Integer> lines) {
        for (int i = 0; i + 3 < src.tokens.size(); i++) {
            if (src.is(i, "void") && src.is(i + 1, name) && src.is(i + 2, "(") && src.is(i + 3, ")")) {
                lines.add(src.tokens.get(i + 1).line);
            }
        }
    }

    private static void type(JavaSource src, String name, Set<Integer> lines) {
        for (int i = 0; i < src.tokens.size(); i++) {
            Token t = src.tokens.get(i);
            if (t.kind == JavaSource.Kind.IDENT && t.text.equals(name)
                    && !(src.is(i - 1, ".") && !isImportLine(src, i))) {
                lines.add(t.line);
            }
        }
    }

    private static boolean isImportLine(JavaSource src, int i) {
        int line = src.tokens.get(i).line;
        for (int j = i; j >= 0 && src.tokens.get(j).line == line; j--) {
            if (src.is(j, "import")) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------

    /** Spring Data repository types that already include the CRUD methods. */
    private static final Set<String> CRUD_REPOSITORIES = new java.util.HashSet<>(java.util.Arrays.asList(
            "JpaRepository", "MongoRepository", "ElasticsearchRepository", "R2dbcRepository", "Neo4jRepository",
            "CassandraRepository", "JdbcRepository", "QuerydslJpaRepository", "KeyValueRepository", "RedisRepository"));

    private static Rule custom(JavaSource src, String what, Context ctx, Set<Integer> lines) {
        switch (what) {
            case "removed-java-ee" -> {
                if (ctx.javaVersion > 0 && ctx.javaVersion < 11) {
                    for (Name n : src.names) {
                        boolean ee = under(n.text, "javax.xml.bind") || under(n.text, "javax.activation")
                                || under(n.text, "javax.xml.ws") || under(n.text, "javax.jws")
                                || under(n.text, "javax.xml.soap") || under(n.text, "javax.annotation.PostConstruct")
                                || under(n.text, "javax.annotation.PreDestroy") || under(n.text, "javax.annotation.Resource")
                                || under(n.text, "javax.annotation.Generated");
                        if (ee) {
                            lines.add(n.line);
                        }
                    }
                }
                return null;
            }
            case "script-engine" -> {
                for (int i = 0; i + 3 < src.tokens.size(); i++) {
                    if (src.is(i, "getEngineByName") && src.is(i + 1, "(")) {
                        Token arg = src.tokens.get(i + 2);
                        if (arg.kind == JavaSource.Kind.STRING && SCRIPT_ENGINES.contains(arg.text.toLowerCase())) {
                            lines.add(arg.line);
                        }
                    }
                }
                return null;
            }
            case "junit4", "junit4-vintage" -> {
                if (!src.isTest()) {
                    return null;
                }
                boolean junit4 = false;
                for (Name n : src.names) {
                    if (n.isImport && (JUNIT4_MARKERS.contains(n.text) || n.text.startsWith("org.junit.Assert."))) {
                        junit4 = true;
                    }
                }
                if (!junit4) {
                    return null;
                }
                boolean wantVintage = what.equals("junit4-vintage");
                boolean breaking = ctx.springBoot && !ctx.vintageEngine;
                if (breaking == wantVintage) {
                    return null;
                }
                for (int i = 0; i + 1 < src.tokens.size(); i++) {
                    if (src.is(i, "@") && src.is(i + 1, "Test")) {
                        lines.add(src.tokens.get(i).line);
                    }
                }
                return null;
            }
            case "http-status" -> {
                httpStatus(src, lines);
                return null;
            }
            case "paging-repository" -> {
                // an interface extending a sorting repository but none of the CRUD ones
                for (int i = 0; i + 1 < src.tokens.size(); i++) {
                    if (!src.is(i, "interface")) {
                        continue;
                    }
                    int sortingLine = -1;
                    boolean crud = false;
                    int depth = 0;
                    for (int j = i + 1; j < src.tokens.size() && !src.is(j, "{"); j++) {
                        Token t = src.tokens.get(j);
                        if (t.is("<")) {
                            depth++;
                        } else if (t.is(">")) {
                            depth--;
                        } else if (depth == 0 && t.kind == JavaSource.Kind.IDENT) {
                            if (t.text.equals("PagingAndSortingRepository") || t.text.equals("ReactiveSortingRepository")
                                    || t.text.equals("RxJava3SortingRepository")) {
                                sortingLine = t.line;
                            } else if (t.text.endsWith("CrudRepository") || CRUD_REPOSITORIES.contains(t.text)) {
                                crud = true;
                            }
                        }
                    }
                    if (sortingLine > 0 && !crud) {
                        lines.add(sortingLine);
                    }
                }
                return null;
            }
            case "hibernate-criteria" -> {
                // createCriteria(...) is also MyBatis Generator's Example API; only count it next to Hibernate types
                boolean hibernate = false;
                for (Name n : src.names) {
                    if (n.isImport && under(n.text, "org.hibernate")) {
                        hibernate = true;
                    }
                }
                if (hibernate) {
                    for (int i = 0; i + 2 < src.tokens.size(); i++) {
                        if (src.is(i, ".") && src.is(i + 1, "createCriteria") && src.is(i + 2, "(")) {
                            lines.add(src.tokens.get(i + 1).line);
                        }
                    }
                }
                return null;
            }
            case "httpclient4-resttemplate" -> {
                boolean httpClient4 = false;
                for (Name n : src.names) {
                    if (under(n.text, "org.apache.http.impl.client") || under(n.text, "org.apache.http.client")) {
                        httpClient4 = true;
                    }
                }
                if (httpClient4) {
                    for (Token t : src.tokens) {
                        if (t.kind == JavaSource.Kind.IDENT && t.text.equals("HttpComponentsClientHttpRequestFactory")) {
                            lines.add(t.line);
                        }
                    }
                }
                return null;
            }
            default -> throw new IllegalStateException("Unknown custom check " + what);
        }
    }

    /**
     * HttpStatus x = ....getStatusCode(...) no longer compiles, and neither do ResponseEntityExceptionHandler
     * overrides that declare an HttpStatus parameter.
     */
    private static void httpStatus(JavaSource src, Set<Integer> lines) {
        boolean handler = false;
        for (int i = 0; i + 1 < src.tokens.size(); i++) {
            if (src.is(i, "extends") && src.is(i + 1, "ResponseEntityExceptionHandler")) {
                handler = true;
            }
        }
        for (int i = 0; i + 2 < src.tokens.size(); i++) {
            if (!src.is(i, "HttpStatus") || src.is(i - 1, ".") || src.is(i + 1, ".")) {
                continue;
            }
            Token var = src.tokens.get(i + 1);
            if (var.kind != JavaSource.Kind.IDENT) {
                continue;
            }
            if (src.is(i + 2, "=")) {
                for (int j = i + 3; j + 1 < src.tokens.size() && !src.is(j, ";"); j++) {
                    if (src.is(j, "getStatusCode") && src.is(j + 1, "(")) {
                        lines.add(src.tokens.get(i).line);
                        break;
                    }
                }
            } else if (handler && (src.is(i + 2, ",") || src.is(i + 2, ")"))) {
                int depth = 0;
                for (int j = i - 1; j >= 0; j--) {
                    if (src.is(j, ")")) {
                        depth++;
                    } else if (src.is(j, "(")) {
                        if (depth == 0) {
                            Token method = src.at(j - 1);
                            if (method != null && method.text.startsWith("handle")) {
                                lines.add(src.tokens.get(i).line);
                            }
                            break;
                        }
                        depth--;
                    }
                }
            }
        }
    }
}
