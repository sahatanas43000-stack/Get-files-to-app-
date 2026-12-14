package com.getfilestoapp;

import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Uploads generated files to a GitHub repo with the Contents API. The workflow file goes last so the build starts once. */
public final class GithubPusher {
    private static final String WORKFLOW = ".github/workflows/build-apk.yml";

    public static void push(String token, String repo, Map<String, String> files, AiClient.Progress progress) throws Exception {
        List<String> paths = new ArrayList<>(files.keySet());
        if (paths.remove(WORKFLOW)) paths.add(WORKFLOW);
        int i = 0;
        for (String path : paths) {
            i++;
            progress.on("Uploading " + i + "/" + paths.size() + ": " + path);
            String url = "https://api.github.com/repos/" + repo + "/contents/" + encode(path);
            String sha = null;
            Resp get = call("GET", url, token, null);
            if (get.code == 200) sha = new JSONObject(get.body).optString("sha", null);
            else if (get.code != 404) throw new IOException(explain(get));
            JSONObject body = new JSONObject();
            body.put("message", "Add " + path + " via Get Files to App");
            body.put("content", Base64.getEncoder().encodeToString(files.get(path).getBytes(StandardCharsets.UTF_8)));
            if (sha != null && !sha.isEmpty()) body.put("sha", sha);
            Resp put = call("PUT", url, token, body.toString());
            if (put.code != 200 && put.code != 201) throw new IOException(explain(put));
        }
    }

    private static String explain(Resp r) {
        String hint = "";
        if (r.code == 401) hint = " (check your GitHub token)";
        else if (r.code == 403) hint = " (token needs repo write access and Workflows permission)";
        else if (r.code == 404) hint = " (repo name wrong, or token cannot see this repo)";
        return "GitHub HTTP " + r.code + hint + ": " + AiClient.trim(r.body, 200);
    }

    private static String encode(String path) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (String seg : path.split("/")) {
            if (sb.length() > 0) sb.append('/');
            sb.append(URLEncoder.encode(seg, "UTF-8").replace("+", "%20"));
        }
        return sb.toString();
    }

    private static final class Resp { int code; String body; }

    private static Resp call(String method, String url, String token, String json) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(30000);
            c.setReadTimeout(60000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "GetFilesToApp");
            if (json != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream os = c.getOutputStream()) { os.write(json.getBytes(StandardCharsets.UTF_8)); }
            }
            Resp r = new Resp();
            r.code = c.getResponseCode();
            r.body = AiClient.read(r.code >= 400 ? c.getErrorStream() : c.getInputStream());
            return r;
        } finally {
            c.disconnect();
        }
    }
}
