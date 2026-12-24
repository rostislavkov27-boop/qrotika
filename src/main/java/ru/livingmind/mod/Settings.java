package ru.livingmind.mod;

import net.minecraftforge.fml.loading.FMLPaths;
import ru.livingmind.brain.Config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Настройки и поток для запросов к языковой модели (чтобы игра не подвисала). */
final class Settings {
    static final ExecutorService AI = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "LivingMind-AI");
        t.setDaemon(true);
        return t;
    });
    private static Config config;

    private static Path file() { return FMLPaths.CONFIGDIR.get().resolve("livingmind.properties"); }

    static Config get() {
        if (config == null) reload();
        return config;
    }

    static void reload() {
        try {
            config = Config.load(file());
        } catch (IOException | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("Не удалось прочитать livingmind.properties", e);
            config = new Config();
        }
    }

    static void save() {
        try {
            get().save(file());
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().error("Не удалось сохранить livingmind.properties", e);
        }
    }
}
