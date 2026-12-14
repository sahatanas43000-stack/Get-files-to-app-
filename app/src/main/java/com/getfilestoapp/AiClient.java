package com.getfilestoapp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Minimal OpenAI-compatible /chat/completions client with auto-continue for long outputs. */
public final class AiClient {
    public interface Progress { void on(String message); }

    private static final int MAX_ROUNDS = 8;

    public static String generate(String baseUrl, String key, String model, String system, String user,
                                  Progress progress) throws Exception {
        JSONArray messages = new JSONArray();
        messages.put(msg("system", system));
        messages.put(msg("user", user));
        StringBuilder all = new StringBuilder();
        for (int round = 1; round <= MAX_ROUNDS; round++) {
            progress.on(round == 1 ? "Asking the AI to build your app..." : "Output was long, continuing (part " + round + ")...");
            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("messages", messages);
            body.put("stream", false);
            JSONObject resp = new JSONObject(post(endpoint(baseUrl), key, body.toString()));
            JSONArray choices = resp.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new IOException("The AI returned no answer: " + trim(resp.toString(), 300));
            }
            JSONObject choice = choices.getJSONObject(0);
            JSONObject message = choice.optJSONObject("message");
            String part = message == null ? "" : message.optString("content", "");
            all.append(part);
            String finish = choice.optString("finish_reason", "stop");
            if (!"length".equals(finish)) break;
            messages.put(msg("assistant", part));
            messages.put(msg("user", "Continue exactly where you stopped. Do not repeat anything. Output only the remaining text."));
        }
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

    private static String post(String url, String key, String json) throws Exception {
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
                String text = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
                if (code < 400) return text;
                last = new IOException("HTTP " + code + ": " + trim(text, 300));
                if (code != 429 && code < 500) throw last;
            } catch (java.net.SocketTimeoutException e) {
                last = new IOException("The AI took too long to answer (timeout).");
            } finally {
                c.disconnect();
            }
            Thread.sleep(4000L * attempt);
        }
        throw last == null ? new IOException("Request failed") : last;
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
