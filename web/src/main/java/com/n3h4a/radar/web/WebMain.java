package com.n3h4a.radar.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

import com.n3h4a.radar.Analyzer;
import com.n3h4a.radar.Assessment;
import com.n3h4a.radar.report.MarkdownReport;
import com.n3h4a.radar.report.RadarJson;

/**
 * Browser entry point. TeaVM compiles this, with the unchanged Java analysis, to JavaScript, so the page assesses
 * a project with exactly the same rules as the command line, and no source code leaves the browser.
 *
 * <p>Files cross from JavaScript as one string: path, NUL, content, NUL, path, NUL, content, ...
 */
public final class WebMain {

    public static final String VERSION = "0.1.0";

    private WebMain() {
    }

    @JSFunctor
    public interface AnalyzeFunction extends JSObject {
        String analyze(String packedFiles, int targetJava);
    }

    @JSFunctor
    public interface MarkdownFunction extends JSObject {
        String markdown(String packedFiles, int targetJava, String title);
    }

    @JSFunctor
    public interface WantedFunction extends JSObject {
        boolean wanted(String path);
    }

    @JSBody(params = { "a", "m", "w" }, script = "window.javaUpgradeRadar = {analyze: a, markdown: m, wanted: w};")
    private static native void export(AnalyzeFunction a, MarkdownFunction m, WantedFunction w);

    public static void main(String[] args) {
        export(WebMain::analyze, WebMain::markdown, Analyzer::wanted);
    }

    public static String analyze(String packedFiles, int targetJava) {
        try {
            return RadarJson.render(run(packedFiles, targetJava), VERSION);
        } catch (RuntimeException e) {
            String m = e.getMessage() == null ? e.getClass().getName() : e.getMessage();
            return "{\"error\": " + RadarJson.str(m) + "}";
        }
    }

    public static String markdown(String packedFiles, int targetJava, String title) {
        try {
            return MarkdownReport.render(run(packedFiles, targetJava), title, 3);
        } catch (RuntimeException e) {
            return "";
        }
    }

    static Assessment run(String packedFiles, int targetJava) {
        return Analyzer.analyze(unpack(packedFiles), targetJava == 17 ? 17 : 21);
    }

    static Map<String, String> unpack(String packed) {
        Map<String, String> files = new LinkedHashMap<>();
        int i = 0;
        while (i < packed.length()) {
            int a = packed.indexOf('\0', i);
            if (a < 0) {
                break;
            }
            int b = packed.indexOf('\0', a + 1);
            if (b < 0) {
                b = packed.length();
            }
            files.put(packed.substring(i, a), packed.substring(a + 1, b));
            i = b + 1;
        }
        return files;
    }
}
