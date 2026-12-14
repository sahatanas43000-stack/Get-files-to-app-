package com.getfilestoapp;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adds the deterministic build scaffolding (Gradle, workflow, icon) around the AI-written sources. Pure Java. */
public final class ProjectTemplate {
    private static final Pattern PKG = Pattern.compile("(?m)^\\s*package\\s+([a-zA-Z_][\\w.]*)\\s*;");
    private static final Pattern VALID_ID = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");
    private static final String MAIN = "app/src/main/";

    /** @param t template name -> content (settings.gradle, build.gradle, ...) */
    public static LinkedHashMap<String, String> build(ProjectParser.Result r, Map<String, String> t) {
        LinkedHashMap<String, String> src = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : r.files.entrySet()) {
            if (e.getKey().startsWith(MAIN)) src.put(e.getKey(), e.getValue());
        }
        String manifestKey = MAIN + "AndroidManifest.xml";
        if (!src.containsKey(manifestKey)) throw new IllegalStateException("AndroidManifest.xml is missing in the AI output");
        boolean hasJava = false;
        for (String k : src.keySet()) if (k.endsWith(".java")) hasJava = true;
        boolean hasAssetsIndex = src.containsKey(MAIN + "assets/index.html");
        if (!hasJava && !hasAssetsIndex) throw new IllegalStateException("No Java source in the AI output");

        // Application id: prefer the package the Java code really uses.
        String javaPkg = "";
        for (Map.Entry<String, String> e : src.entrySet()) {
            if (!e.getKey().endsWith(".java")) continue;
            Matcher m = PKG.matcher(e.getValue());
            if (m.find()) { javaPkg = m.group(1); break; }
        }
        String id = r.appId;
        if (!VALID_ID.matcher(id).matches() || (!javaPkg.isEmpty() && !hasPathFor(src, id))) {
            id = !javaPkg.isEmpty() && VALID_ID.matcher(javaPkg).matches() ? javaPkg : "com.generated.app";
        }
        String name = r.appName.isEmpty() ? "My App" : r.appName.replaceAll("[<>&\"'\\\\]", "").trim();
        if (name.isEmpty()) name = "My App";
        String safe = name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (safe.isEmpty()) safe = "App";

        // Manifest fix-ups
        String manifest = src.get(manifestKey).replaceAll("\\s+package=\"[^\"]*\"", "");
        boolean hasMipmap = false, hasIconFile = false;
        for (String k : src.keySet()) {
            if (k.contains("/res/mipmap")) hasMipmap = true;
            if (k.startsWith(MAIN + "res/drawable/ic_launcher.")) hasIconFile = true;
        }
        if (!hasMipmap) {
            manifest = manifest.replace("@mipmap/ic_launcher_round", "@drawable/ic_launcher")
                               .replace("@mipmap/ic_launcher", "@drawable/ic_launcher");
        }
        if (!manifest.contains("android:icon")) {
            manifest = manifest.replaceFirst("<application", "<application android:icon=\"@drawable/ic_launcher\"");
        }
        src.put(manifestKey, manifest);
        if (manifest.contains("@drawable/ic_launcher") && !hasIconFile) {
            src.put(MAIN + "res/drawable/ic_launcher.xml", t.get("icon.xml"));
        }

        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        out.put("settings.gradle", fill(t.get("settings.gradle"), id, name, safe));
        out.put("build.gradle", t.get("build.gradle"));
        out.put("gradle.properties", t.get("gradle.properties"));
        out.put("app/build.gradle", fill(t.get("app_build.gradle"), id, name, safe));
        out.put(".gitignore", t.get("gitignore"));
        out.put(".github/workflows/build-apk.yml", fill(t.get("workflow.yml"), id, name, safe));
        out.putAll(src);
        r.appId = id;
        r.appName = name;
        return out;
    }

    private static boolean hasPathFor(Map<String, String> src, String id) {
        String p = "/" + id.replace('.', '/') + "/";
        for (String k : src.keySet()) if (k.contains(p)) return true;
        return false;
    }

    private static String fill(String s, String id, String name, String safe) {
        return s.replace("%%APP_ID%%", id).replace("%%APP_NAME%%", name).replace("%%NAME_SAFE%%", safe);
    }
}
