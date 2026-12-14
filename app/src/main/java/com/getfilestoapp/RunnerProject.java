package com.getfilestoapp;

import java.util.Map;

/** Builds a "Termux script runner" app deterministically (no AI needed). Pure Java. */
public final class RunnerProject {
    public static ProjectParser.Result build(String appName, Map<String, String> scripts, Map<String, String> tpl) {
        String name = (appName == null || appName.trim().isEmpty()) ? "Script Runner" : appName.trim();
        String safe = name.toLowerCase().replaceAll("[^a-z0-9]+", "");
        if (safe.isEmpty() || Character.isDigit(safe.charAt(0))) safe = "app" + safe;
        String id = "com.generated." + safe;
        ProjectParser.Result r = new ProjectParser.Result();
        r.appId = id;
        r.appName = name;
        r.files.put("app/src/main/AndroidManifest.xml", fill(tpl.get("runner/AndroidManifest.xml"), id, name));
        r.files.put("app/src/main/java/" + id.replace('.', '/') + "/MainActivity.java",
                fill(tpl.get("runner/MainActivity.java"), id, name));
        for (Map.Entry<String, String> e : scripts.entrySet()) {
            String file = e.getKey().replace('\\', '/');
            file = file.substring(file.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
            if (file.isEmpty()) continue;
            r.files.put("app/src/main/assets/scripts/" + file, e.getValue());
        }
        return r;
    }

    private static String fill(String s, String id, String name) {
        return s.replace("%%APP_ID%%", id).replace("%%APP_NAME%%", name.replaceAll("[<>&\"'\\\\]", ""));
    }
}
