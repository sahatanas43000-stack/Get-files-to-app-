package com.getfilestoapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1, REQ_SAVE = 2;
    private static final int MAX_FILE_BYTES = 2_000_000, MAX_TOTAL_CHARS = 250_000, MAX_FILE_CHARS = 60_000;

    private static final int BG = Color.parseColor("#0B1020"), CARD = Color.parseColor("#151B30"),
            ACCENT = Color.parseColor("#6C8CFF"), TXT = Color.parseColor("#EAF0FF"), MUTED = Color.parseColor("#8F9BB8");

    private static final class Picked { String name; String text; long size; }

    private final List<Picked> picked = new ArrayList<>();
    private int totalChars = 0;
    private LinkedHashMap<String, String> resultFiles;
    private String resultName = "app";

    private SharedPreferences prefs;
    private TextView filesInfo, status, resultInfo;
    private EditText description;
    private Button buildBtn, saveBtn, pushBtn;
    private ProgressBar progress;
    private LinearLayout resultCard, savedList;
    private TextView logView;
    private ScrollView logScroll;
    private volatile boolean busy = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cfg", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(24), dp(16), dp(32));
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);

        LinearLayout head = row();
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("Get Files to App", 24, TXT, true));
        titles.addView(text("Your files in, a ready Android app out", 13, MUTED, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = button("Settings", false);
        settings.setOnClickListener(v -> showSettings());
        head.addView(settings);
        col.addView(head);

        LinearLayout c1 = card(col, "1. Your files");
        Button pick = button("Pick files (ZIP is fine)", false);
        pick.setOnClickListener(v -> pickFiles());
        c1.addView(pick);
        filesInfo = text("No files yet.", 13, MUTED, false);
        filesInfo.setPadding(0, dp(8), 0, 0);
        c1.addView(filesInfo);

        LinearLayout c2 = card(col, "2. What should the app do? (optional)");
        description = new EditText(this);
        description.setHint("Example: make a notes app from these files");
        description.setHintTextColor(MUTED);
        description.setTextColor(TXT);
        description.setMinLines(3);
        description.setGravity(Gravity.TOP);
        description.setBackground(round(Color.parseColor("#0E1428"), 12));
        description.setPadding(dp(12), dp(10), dp(12), dp(10));
        c2.addView(description, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout c3 = card(col, "3. Build");
        buildBtn = button("Build app with AI", true);
        buildBtn.setOnClickListener(v -> build());
        c3.addView(buildBtn);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        c3.addView(progress, new LinearLayout.LayoutParams(-1, dp(6)));
        status = text("", 13, MUTED, false);
        status.setPadding(0, dp(8), 0, 0);
        c3.addView(status);

        LinearLayout cLog = card(col, "Live activity (what the AI is doing)");
        logScroll = new ScrollView(this);
        logScroll.setBackground(round(Color.parseColor("#05070F"), 12));
        logView = new TextView(this);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextSize(11);
        logView.setTextColor(Color.parseColor("#38E0A1"));
        logView.setPadding(dp(10), dp(8), dp(10), dp(8));
        logView.setText("Waiting...\n");
        logScroll.addView(logView);
        cLog.addView(logScroll, new LinearLayout.LayoutParams(-1, dp(170)));

        resultCard = card(col, "Result");
        resultCard.setVisibility(View.GONE);
        resultInfo = text("", 13, TXT, false);
        resultCard.addView(resultInfo);
        LinearLayout actions = row();
        saveBtn = button("Save ZIP", false);
        saveBtn.setOnClickListener(v -> saveZip());
        pushBtn = button("Push to GitHub", true);
        pushBtn.setOnClickListener(v -> confirmPush());
        actions.addView(saveBtn, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(pushBtn, new LinearLayout.LayoutParams(0, -2, 1));
        resultCard.addView(actions);

        LinearLayout cSaved = card(col, "Saved in this app");
        savedList = new LinearLayout(this);
        savedList.setOrientation(LinearLayout.VERTICAL);
        cSaved.addView(savedList);
        refreshSaved();
    }

    // ------------------------------------------------------------------ file picking

    private void pickFiles() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_PICK);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_PICK) {
            final List<Uri> uris = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            setStatus("Reading files...", true);
            new Thread(() -> {
                for (Uri u : uris) {
                    try { readUri(u); } catch (Exception e) { /* skip unreadable file */ }
                }
                runOnUiThread(() -> { refreshFiles(); setStatus("", false); });
            }).start();
        } else if (req == REQ_SAVE && data.getData() != null && resultFiles != null) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(ZipUtil.zip(resultFiles));
                toast("ZIP saved");
            } catch (Exception e) {
                toast("Could not save: " + e.getMessage());
            }
        }
    }

    private void readUri(Uri u) throws Exception {
        String name = displayName(u);
        byte[] bytes;
        try (InputStream in = getContentResolver().openInputStream(u)) { bytes = readLimited(in, MAX_FILE_BYTES * 10); }
        if (name.toLowerCase().endsWith(".zip")) {
            try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
                ZipEntry e;
                int count = 0;
                while ((e = z.getNextEntry()) != null && count < 400) {
                    String n = e.getName();
                    if (e.isDirectory() || n.contains("node_modules/") || n.contains(".git/") || n.contains("__MACOSX")) continue;
                    count++;
                    addPicked(n, readLimited(z, MAX_FILE_BYTES));
                }
            }
        } else {
            addPicked(name, bytes);
        }
    }

    private synchronized void addPicked(String name, byte[] bytes) {
        Picked p = new Picked();
        p.name = name;
        p.size = bytes.length;
        boolean binary = bytes.length > MAX_FILE_BYTES;
        for (int i = 0; i < Math.min(bytes.length, 4096) && !binary; i++) if (bytes[i] == 0) binary = true;
        if (!binary) {
            String t = new String(bytes, StandardCharsets.UTF_8);
            if (t.length() > MAX_FILE_CHARS) t = t.substring(0, MAX_FILE_CHARS) + "\n[...file truncated...]\n";
            if (totalChars + t.length() <= MAX_TOTAL_CHARS) { p.text = t; totalChars += t.length(); }
        }
        picked.add(p);
    }

    private static byte[] readLimited(InputStream in, int max) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (bos.size() + n > max) { bos.write(buf, 0, Math.max(0, max - bos.size())); break; }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private String displayName(Uri u) {
        String name = "file";
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) { }
        return name;
    }

    private void refreshFiles() {
        if (picked.isEmpty()) { filesInfo.setText("No files yet."); return; }
        StringBuilder sb = new StringBuilder();
        int used = 0, skipped = 0;
        for (Picked p : picked) { if (p.text != null) used++; else skipped++; }
        sb.append(used).append(" file(s) ready");
        if (skipped > 0) sb.append(", ").append(skipped).append(" skipped (binary or too big)");
        sb.append("\n");
        int shown = 0;
        for (Picked p : picked) { if (shown++ >= 12) { sb.append("..."); break; } sb.append(p.text != null ? "• " : "× ").append(p.name).append("\n"); }
        filesInfo.setText(sb.toString().trim());
    }

    // ------------------------------------------------------------------ build

    private static boolean isScript(String n) {
        String l = n.toLowerCase();
        return l.endsWith(".sh") || l.endsWith(".bash") || l.endsWith(".py");
    }

    private void build() {
        if (busy) return;
        final String desc = description.getText().toString().trim();
        if (picked.isEmpty() && desc.isEmpty()) { toast("Pick files or describe the app"); return; }
        boolean hasScripts = false;
        for (Picked p : picked) if (p.text != null && isScript(p.name)) hasScripts = true;
        if (!hasScripts) { buildAi(desc); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Termux script found")
                .setMessage("Make a Terminal Runner app that runs your script(s) in Termux? This needs no AI and is instant.")
                .setNegativeButton("Use AI instead", (d, w) -> buildAi(desc))
                .setPositiveButton("Terminal app", (d, w) -> buildRunner(desc))
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void buildRunner(final String desc) {
        busy = true;
        buildBtn.setEnabled(false);
        resultCard.setVisibility(View.GONE);
        setStatus("Building the terminal app...", true);
        final List<Picked> copy = new ArrayList<>(picked);
        new Thread(() -> {
            try {
                Map<String, String> scripts = new LinkedHashMap<>();
                for (Picked p : copy) if (p.text != null && isScript(p.name)) scripts.put(p.name, p.text);
                logAsync("Termux script mode: " + scripts.size() + " script(s) -> terminal app (no AI)");
                String name = desc.isEmpty() ? "Termux Runner" : desc.split("\n")[0].trim();
                if (name.length() > 30) name = name.substring(0, 30).trim();
                Map<String, String> tpl = loadTemplates();
                ProjectParser.Result r = RunnerProject.build(name, scripts, tpl);
                LinkedHashMap<String, String> built = ProjectTemplate.build(r, tpl);
                logAsync("Generated " + built.size() + " files for " + r.appName);
                final ProjectParser.Result fr = r;
                runOnUiThread(() -> showResult(fr, built));
            } catch (Exception e) {
                logAsync("Failed: " + e.getMessage());
                runOnUiThread(() -> setStatus("Failed: " + e.getMessage(), false));
            } finally {
                busy = false;
                runOnUiThread(() -> buildBtn.setEnabled(true));
            }
        }).start();
    }

    private void buildAi(final String desc) {
        final String base = prefs.getString("base", ""), key = prefs.getString("key", ""), model = prefs.getString("model", "");
        if (base.isEmpty() || key.isEmpty() || model.isEmpty()) {
            toast("First fill in the AI API in Settings");
            showSettings();
            return;
        }

        final StringBuilder user = new StringBuilder("Build an Android app from these input files.\n");
        if (!desc.isEmpty()) user.append("User description: ").append(desc).append("\n");
        StringBuilder skipped = new StringBuilder();
        for (Picked p : picked) if (p.text == null) skipped.append(p.name).append(", ");
        if (skipped.length() > 0) user.append("Binary or oversized files not included (only their names): ").append(skipped).append("\n");
        int used = 0, chars = 0;
        for (Picked p : picked) {
            if (p.text == null) continue;
            used++;
            chars += p.text.length();
            user.append("===INPUT: ").append(p.name).append("===\n").append(p.text).append("\n===ENDINPUT===\n");
        }
        log("Sending " + used + " file(s), " + chars + " characters to the AI (" + model + ")");

        busy = true;
        buildBtn.setEnabled(false);
        resultCard.setVisibility(View.GONE);
        setStatus("Starting...", true);
        final String[] lastPath = {""};
        new Thread(() -> {
            try {
                String system = asset("system_prompt.txt");
                Map<String, String> templates = loadTemplates();
                String error = null;
                ProjectParser.Result r = null;
                LinkedHashMap<String, String> built = null;
                AiClient.Progress prog = m -> runOnUiThread(() -> { setStatus(m, true); log(m); });
                AiClient.Live live = text -> {
                    int idx = text.lastIndexOf("===FILE:");
                    String path = "";
                    if (idx >= 0) {
                        int e = text.indexOf("===", idx + 8);
                        path = (e > idx ? text.substring(idx + 8, e) : text.substring(idx + 8).split("\n")[0]).trim();
                    }
                    int done = 0, at = 0;
                    while ((at = text.indexOf("===END===", at)) >= 0) { done++; at += 9; }
                    final String cur = path;
                    final int d = done, len = text.length();
                    runOnUiThread(() -> {
                        setStatus("AI is writing: " + (cur.isEmpty() ? "(planning)" : cur) + "\n" + d + " file(s) finished, " + len + " characters", true);
                        if (!cur.isEmpty() && !cur.equals(lastPath[0])) { lastPath[0] = cur; log("Writing " + cur); }
                    });
                };
                for (int attempt = 1; attempt <= 2 && built == null; attempt++) {
                    String prompt = user.toString();
                    if (error != null) prompt += "\nPrevious attempt failed: " + error + ". Resend the COMPLETE project in the exact output format.";
                    String raw = AiClient.generate(base, key, model, system, prompt, prog, live);
                    logAsync("AI finished: " + raw.length() + " characters. Checking the project...");
                    r = ProjectParser.parse(raw);
                    try {
                        built = ProjectTemplate.build(r, templates);
                    } catch (IllegalStateException e) {
                        error = e.getMessage();
                        logAsync("Problem: " + error + " - retrying");
                        runOnUiThread(() -> setStatus("The AI answer was incomplete, retrying...", true));
                    }
                }
                if (built == null) throw new IllegalStateException(error);
                final LinkedHashMap<String, String> fb = built;
                final ProjectParser.Result fr = r;
                logAsync("Project ready: " + fb.size() + " files");
                runOnUiThread(() -> showResult(fr, fb));
            } catch (Exception e) {
                logAsync("Failed: " + e.getMessage());
                runOnUiThread(() -> setStatus("Failed: " + e.getMessage(), false));
            } finally {
                busy = false;
                runOnUiThread(() -> buildBtn.setEnabled(true));
            }
        }).start();
    }

    private void showResult(ProjectParser.Result r, LinkedHashMap<String, String> files) {
        showFiles(r.appName, r.appId, files);
        try {
            File dir = new File(getFilesDir(), "projects");
            dir.mkdirs();
            try (FileOutputStream fo = new FileOutputStream(new File(dir, resultName + ".zip"))) { fo.write(ZipUtil.zip(files)); }
            log("Saved inside this app: " + resultName + ".zip");
            refreshSaved();
        } catch (Exception e) {
            log("Could not save inside the app: " + e.getMessage());
        }
        setStatus("Done. The project is saved in this app. Push it to GitHub to get the APK.", false);
        final String token = prefs.getString("ghtoken", ""), repo = prefs.getString("ghrepo", "");
        if (prefs.getBoolean("autopush", false) && !token.isEmpty() && repo.matches("[\\w.-]+/[\\w.-]+")) {
            push(token, repo);
        }
    }

    private void showFiles(String appName, String appId, LinkedHashMap<String, String> files) {
        resultFiles = files;
        resultName = appName.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (resultName.isEmpty()) resultName = "app";
        StringBuilder sb = new StringBuilder();
        sb.append(appName).append(appId.isEmpty() ? "" : "  (" + appId + ")").append("\n").append(files.size()).append(" files:\n");
        int n = 0;
        for (String p : files.keySet()) { if (n++ >= 25) { sb.append("..."); break; } sb.append("• ").append(p).append("\n"); }
        resultInfo.setText(sb.toString().trim());
        resultCard.setVisibility(View.VISIBLE);
    }

    private void refreshSaved() {
        savedList.removeAllViews();
        File[] zips = new File(getFilesDir(), "projects").listFiles((d, n) -> n.endsWith(".zip"));
        if (zips == null || zips.length == 0) {
            savedList.addView(text("Nothing saved yet. Finished projects stay here.", 13, MUTED, false));
            return;
        }
        Arrays.sort(zips, Comparator.comparingLong(File::lastModified).reversed());
        SimpleDateFormat fmt = new SimpleDateFormat("d MMM HH:mm", Locale.US);
        for (final File f : zips) {
            TextView t = text(f.getName().replace(".zip", "") + "\n" + fmt.format(new Date(f.lastModified())) + " · " + (f.length() / 1024) + " KB   (tap to open)", 13, TXT, false);
            t.setBackground(round(Color.parseColor("#0E1428"), 12));
            t.setPadding(dp(12), dp(10), dp(12), dp(10));
            t.setOnClickListener(v -> loadSaved(f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            savedList.addView(t, lp);
        }
    }

    private void loadSaved(File f) {
        try (ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(f))) {
            LinkedHashMap<String, String> files = new LinkedHashMap<>();
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                files.put(e.getName(), new String(readLimited(z, MAX_FILE_BYTES), StandardCharsets.UTF_8));
            }
            showFiles(f.getName().replace(".zip", ""), "", files);
            setStatus("Opened saved project. You can save the ZIP or push it to GitHub.", false);
        } catch (Exception ex) {
            toast("Could not open: " + ex.getMessage());
        }
    }

    private void log(String m) {
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + m + "\n";
        logView.append(line);
        if (logView.getText().length() > 12000) logView.setText(logView.getText().subSequence(6000, logView.getText().length()));
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void logAsync(String m) { runOnUiThread(() -> log(m)); }

    private void saveZip() {
        if (resultFiles == null) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, resultName + ".zip");
        startActivityForResult(i, REQ_SAVE);
    }

    private void confirmPush() {
        if (resultFiles == null || busy) return;
        final String token = prefs.getString("ghtoken", ""), repo = prefs.getString("ghrepo", "");
        if (token.isEmpty() || !repo.matches("[\\w.-]+/[\\w.-]+")) {
            toast("Set GitHub token and repo (owner/name) in Settings");
            showSettings();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Push to GitHub?")
                .setMessage("Upload " + resultFiles.size() + " files to " + repo + ". Files with the same path will be overwritten. The APK is built automatically afterwards.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Push", (d, w) -> push(token, repo))
                .show();
    }

    private void push(final String token, final String repo) {
        busy = true;
        pushBtn.setEnabled(false);
        setStatus("Uploading...", true);
        final LinkedHashMap<String, String> files = resultFiles;
        new Thread(() -> {
            try {
                GithubPusher.push(token, repo, files, m -> runOnUiThread(() -> { setStatus(m, true); log(m); }));
                logAsync("Pushed to GitHub: " + repo);
                runOnUiThread(() -> setStatus("Pushed! The APK appears in https://github.com/" + repo + "/releases in a few minutes.", false));
            } catch (Exception e) {
                runOnUiThread(() -> setStatus("Push failed: " + e.getMessage(), false));
            } finally {
                busy = false;
                runOnUiThread(() -> pushBtn.setEnabled(true));
            }
        }).start();
    }

    // ------------------------------------------------------------------ settings

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        final EditText base = field(box, "AI Base URL (OpenAI-compatible, usually ends with /v1)", prefs.getString("base", ""), false);
        final EditText key = field(box, "AI API key", prefs.getString("key", ""), true);
        final EditText model = field(box, "Model name", prefs.getString("model", ""), false);
        final EditText ght = field(box, "GitHub token (repo + workflow access)", prefs.getString("ghtoken", ""), true);
        final EditText ghr = field(box, "GitHub repo (owner/name)", prefs.getString("ghrepo", ""), false);
        final CheckBox auto = new CheckBox(this);
        auto.setText("Auto-push to GitHub after every build");
        auto.setTextColor(TXT);
        auto.setChecked(prefs.getBoolean("autopush", false));
        box.addView(auto);
        ScrollView s = new ScrollView(this);
        s.addView(box);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Settings")
                .setView(s)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit().putString("base", base.getText().toString().trim())
                            .putString("key", key.getText().toString().trim())
                            .putString("model", model.getText().toString().trim())
                            .putString("ghtoken", ght.getText().toString().trim())
                            .putString("ghrepo", ghr.getText().toString().trim())
                            .putBoolean("autopush", auto.isChecked()).apply();
                    toast("Saved");
                }).show();
    }

    private EditText field(LinearLayout parent, String label, String value, boolean secret) {
        TextView l = text(label, 12, MUTED, false);
        l.setPadding(0, dp(10), 0, dp(2));
        parent.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(TXT);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_URI));
        parent.addView(e);
        return e;
    }

    // ------------------------------------------------------------------ helpers

    private String asset(String name) throws Exception {
        try (InputStream in = getAssets().open(name)) { return new String(readLimited(in, 1_000_000), StandardCharsets.UTF_8); }
    }

    private Map<String, String> loadTemplates() throws Exception {
        Map<String, String> m = new HashMap<>();
        String[] names = {"settings.gradle", "build.gradle", "gradle.properties", "app_build.gradle", "gitignore", "workflow.yml", "icon.xml",
                "runner/AndroidManifest.xml", "runner/MainActivity.java"};
        for (String n : names) m.put(n, asset(n + ".txt"));
        return m;
    }

    private void setStatus(String s, boolean working) {
        status.setText(s);
        progress.setVisibility(working ? View.VISIBLE : View.GONE);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 16));
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        TextView t = text(title, 15, TXT, true);
        t.setPadding(0, 0, 0, dp(10));
        c.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        parent.addView(c, lp);
        return c;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(round(primary ? ACCENT : Color.parseColor("#232B47"), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }
}
