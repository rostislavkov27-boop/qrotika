package ru.livingmind.brain;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;

/** config/livingmind.properties */
public final class Config {
    public String ai = "off", model = "", url = "", key = "", chatter = "normal";
    public boolean answerEverything = true;

    public static Config load(Path file) throws IOException {
        Config c = new Config();
        if (!Files.exists(file)) { c.save(file); return c; }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { p.load(r); }
        c.ai = p.getProperty("ai", c.ai).trim().toLowerCase();
        c.model = p.getProperty("model", "").trim();
        c.url = p.getProperty("url", "").trim();
        c.key = p.getProperty("key", "").trim();
        c.chatter = p.getProperty("chatter", c.chatter).trim().toLowerCase();
        c.answerEverything = Boolean.parseBoolean(p.getProperty("answer_everything", "true").trim());
        return c;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, """
                # ai = off | ollama | anthropic | openai
                ai=%s
                # model: пусто = по умолчанию (ollama: qwen3.5:4b, anthropic: claude-haiku-5-5)
                model=%s
                # url: пусто = стандартный адрес сервиса
                url=%s
                # key: API-ключ для anthropic или openai. НИКОМУ не показывайте этот файл с ключом
                key=%s
                # chatter = quiet | normal | talkative
                chatter=%s
                # отвечать на любое ваше сообщение в чате, даже издалека
                answer_everything=%s
                """.formatted(ai, model, url.replace("\\", "\\\\"), key, chatter, answerEverything), StandardCharsets.UTF_8);
    }

    public boolean aiOn() { return ai.equals("ollama") || ai.equals("anthropic") || ai.equals("openai"); }
}
