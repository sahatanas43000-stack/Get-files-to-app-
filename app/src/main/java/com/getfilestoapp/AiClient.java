package com.getfilestoapp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Minimal OpenAI-compatible /chat/completions client with auto-continue for long outputs. */
public final class AiClient {
    public interface Progress { void on(String message); }

    private static final int MAX_ROUNDS = 8;

    public interface Live { void onText(String soFar); }

    public static String generate(String baseUrl, String key, String model, String system, String user,
                                  Progress progress, Live live) throws Exception {
        JSONArray messages = new JSONArray();
        messages.put(msg("system", system));
        messages.put(msg("user", user));
        StringBuilder all = new StringBuilder();
        for (int round = 1; round <= MAX_ROUNDS; round++) {
            progress.on(round == 1 ? "Request sent, waiting for the AI..." : "Output was long, asking the AI to continue (part " + round + ")...");
            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("messages", messages);
            body.put("stream", true);
            StringBuilder part = new StringBuilder();
            String finish = request(endpoint(baseUrl), key, body.toString(), all, part, live);
            all.append(part);
            if (!"length".equals(finish)) break;
            messages.put(msg("assistant", part.toString()));
            messages.put(msg("user", "Continue exactly where you stopped. Do not repeat anything. Output only the remaining text."));
        }
        live.onText(all.toString());
        return all.toString();
    }

    static String endpoint(String base) {
        String b = base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b.endsWith("/chat/completions") ? b : b + "/chat/completions";
    }

    private static JSONObject msg(String role, String content) throws Exception {
        return new JSONObject().put("role", role).put("content", content);
    }

    /** Streams (SSE) when the server supports it, otherwise reads a normal JSON answer. Returns finish_reason. */
    private static String request(String url, String key, String json, StringBuilder before, StringBuilder part,
                                  Live live) throws Exception {
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setRequestMethod("POST");
                c.setConnectTimeout(30000);
                c.setReadTimeout(300000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Authorization", "Bearer " + key);
                try (OutputStream os = c.getOutputStream()) { os.write(json.getBytes(StandardCharsets.UTF_8)); }
                int code = c.getResponseCode();
                if (code >= 400) {
                    String text = read(c.getErrorStream());
                    last = new IOException("HTTP " + code + ": " + trim(text, 300));
                    if (code != 429 && code < 500) throw last;
                } else {
                    String type = c.getContentType();
                    if (type != null && type.contains("text/event-stream")) return readStream(c.getInputStream(), before, part, live);
                    return readJson(read(c.getInputStream()), part);
                }
            } catch (java.net.SocketTimeoutException e) {
                last = new IOException("The AI took too long to answer (timeout).");
            } finally {
                c.disconnect();
            }
            Thread.sleep(4000L * attempt);
        }
        throw last == null ? new IOException("Request failed") : last;
    }

    private static String readStream(InputStream in, StringBuilder before, StringBuilder part, Live live) throws Exception {
        String finish = "stop";
        long lastPush = 0;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String d = line.substring(5).trim();
                if (d.equals("[DONE]")) break;
                try {
                    JSONObject o = new JSONObject(d);
                    JSONArray ch = o.optJSONArray("choices");
                    if (ch == null || ch.length() == 0) continue;
                    JSONObject c0 = ch.getJSONObject(0);
                    JSONObject delta = c0.optJSONObject("delta");
                    if (delta != null && !delta.isNull("content")) part.append(delta.getString("content"));
                    if (!c0.isNull("finish_reason")) {
                        String fr = c0.optString("finish_reason", "");
                        if (!fr.isEmpty()) finish = fr;
                    }
                } catch (org.json.JSONException ignored) { }
                long now = System.currentTimeMillis();
                if (now - lastPush > 400) { lastPush = now; live.onText(before.toString() + part); }
            }
        }
        live.onText(before.toString() + part);
        return finish;
    }

    private static String readJson(String text, StringBuilder part) throws Exception {
        JSONObject resp = new JSONObject(text);
        JSONArray choices = resp.optJSONArray("choices");
        if (choices == null || choices.length() == 0) throw new IOException("The AI returned no answer: " + trim(text, 300));
        JSONObject choice = choices.getJSONObject(0);
        JSONObject message = choice.optJSONObject("message");
        if (message != null && !message.isNull("content")) part.append(message.getString("content"));
        return choice.isNull("finish_reason") ? "stop" : choice.optString("finish_reason", "stop");
    }

    static String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    static String trim(String s, int max) { return s.length() <= max ? s : s.substring(0, max) + "..."; }
}
