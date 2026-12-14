package com.getfilestoapp;

import java.util.LinkedHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the model output (APP_ID / APP_NAME header + ===FILE: path=== blocks). Pure Java. */
public final class ProjectParser {
    public static final class Result {
        public String appId = "";
        public String appName = "";
        public final LinkedHashMap<String, String> files = new LinkedHashMap<>();
    }

    private static final Pattern FILE = Pattern.compile("^\\s*={2,}\\s*FILE:\\s*(.+?)\\s*={2,}\\s*$");
    private static final Pattern END = Pattern.compile("^\\s*={2,}\\s*END\\s*={2,}\\s*$");
    private static final Pattern ID = Pattern.compile("^\\s*APP_ID:\\s*(\\S+)\\s*$");
    private static final Pattern NAME = Pattern.compile("^\\s*APP_NAME:\\s*(.+?)\\s*$");

    public static Result parse(String raw) {
        Result r = new Result();
        if (raw == null) return r;
        String[] lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String path = null;
        StringBuilder body = new StringBuilder();
        for (String line : lines) {
            if (path == null) {
                Matcher f = FILE.matcher(line);
                if (f.matches()) { path = normalize(f.group(1)); body.setLength(0); continue; }
                Matcher i = ID.matcher(line);
                if (i.matches() && r.appId.isEmpty()) { r.appId = i.group(1).replace("`", ""); continue; }
                Matcher n = NAME.matcher(line);
                if (n.matches() && r.appName.isEmpty()) { r.appName = n.group(1).replace("`", ""); }
                continue;
            }
            if (END.matcher(line).matches()) { store(r, path, body.toString()); path = null; continue; }
            Matcher f2 = FILE.matcher(line);
            if (f2.matches()) { // missing END marker: close the previous file
                store(r, path, body.toString());
                path = normalize(f2.group(1));
                body.setLength(0);
                continue;
            }
            body.append(line).append('\n');
        }
        if (path != null) store(r, path, body.toString());
        return r;
    }

    private static void store(Result r, String path, String content) {
        if (path == null || path.isEmpty()) return;
        String c = stripFences(content);
        r.files.put(path, c);
    }

    static String stripFences(String content) {
        String[] l = content.split("\n", -1);
        int s = 0, e = l.length;
        while (e > s && l[e - 1].trim().isEmpty()) e--;
        if (s < e && l[s].trim().startsWith("```")) s++;
        if (e > s && l[e - 1].trim().equals("```")) e--;
        StringBuilder sb = new StringBuilder();
        for (int i = s; i < e; i++) sb.append(l[i]).append('\n');
        return sb.toString();
    }

    static String normalize(String p) {
        String s = p.trim().replace("`", "").replace('\\', '/');
        while (s.startsWith("./") || s.startsWith("/")) s = s.startsWith("./") ? s.substring(2) : s.substring(1);
        for (String seg : s.split("/")) if (seg.equals("..")) return "";
        if (s.startsWith("src/main/")) s = "app/" + s;
        return s;
    }
}
