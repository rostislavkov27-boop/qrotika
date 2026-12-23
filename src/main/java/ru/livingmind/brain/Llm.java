package ru.livingmind.brain;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Запрос к языковой модели. Блокирующий: вызывать только вне игрового потока. */
public final class Llm {
    private static final class HttpError extends IOException {
        final int code;
        HttpError(int code, String body) { super("HTTP " + code + " " + body); this.code = code; }
    }

    public static String ask(Config c, String system, String user) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        Map<String, String> headers = new HashMap<>();
        String url;
        List<Object> messages = new ArrayList<>();
        if (c.ai.equals("anthropic")) {
            url = base(c, "https://api.anthropic.com") + "/v1/messages";
            headers.put("x-api-key", c.key);
            headers.put("anthropic-version", "2023-06-01");
            body.put("model", c.model.isEmpty() ? "claude-haiku-5-5" : c.model);
            body.put("max_tokens", 1024);
            body.put("system", system);
            messages.add(Map.of("role", "user", "content", user));
        } else {
            boolean ollama = c.ai.equals("ollama");
            url = base(c, ollama ? "http://127.0.0.1:11434" : "https://api.openai.com") + (ollama ? "/api/chat" : "/v1/chat/completions");
            if (!c.key.isEmpty()) headers.put("Authorization", "Bearer " + c.key);
            body.put("model", !c.model.isEmpty() ? c.model : ollama ? "qwen3.5:4b" : "gpt-4o-mini");
            if (ollama) { body.put("stream", false); body.put("think", false); }
            messages.add(Map.of("role", "system", "content", system));
            messages.add(Map.of("role", "user", "content", user));
        }
        body.put("messages", messages);
        Object reply;
        try {
            reply = Json.parse(post(url, headers, Json.write(body)));
        } catch (HttpError e) {
            if (e.code != 400 || body.remove("think") == null) throw e;
            reply = Json.parse(post(url, headers, Json.write(body)));
        }
        String text = extract(c.ai, (Map<?, ?>) reply);
        if (text.isBlank()) throw new IOException("модель вернула пустой ответ");
        return text;
    }

    private static String base(Config c, String standard) {
        return (c.url.isEmpty() ? standard : c.url).replaceAll("/+$", "");
    }

    private static String extract(String ai, Map<?, ?> r) throws IOException {
        if (ai.equals("anthropic") && r.get("content") instanceof List<?> blocks) {
            StringBuilder s = new StringBuilder();
            for (Object b : blocks)
                if (b instanceof Map<?, ?> m && "text".equals(m.get("type"))) s.append(m.get("text"));
            return s.toString();
        }
        Object message = r.get("message");
        if (ai.equals("openai") && r.get("choices") instanceof List<?> l && !l.isEmpty()) message = ((Map<?, ?>) l.get(0)).get("message");
        if (message instanceof Map<?, ?> m && m.get("content") instanceof String s) return s;
        throw new IOException("непонятный ответ модели");
    }

    private static String post(String url, Map<String, String> headers, String body) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(5000);
        h.setReadTimeout(90000);
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        headers.forEach(h::setRequestProperty);
        try (OutputStream out = h.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        InputStream in = code < 300 ? h.getInputStream() : h.getErrorStream();
        String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        if (code >= 300) throw new HttpError(code, text.length() > 200 ? text.substring(0, 200) : text);
        return text;
    }
}
