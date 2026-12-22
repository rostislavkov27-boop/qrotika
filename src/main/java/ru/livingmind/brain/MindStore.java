package ru.livingmind.brain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Атомарное сохранение памяти с резервной копией. */
public final class MindStore {
    public static Path file(Path dir, String name) {
        // Только ASCII: кириллица в имени файла падает на системах с не-UTF-8 локалью
        StringBuilder safe = new StringBuilder();
        for (char c : name.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if (c < 128 && (Character.isLetterOrDigit(c) || c == '-')) safe.append(c);
            else safe.append('_').append(Integer.toHexString(c));
        }
        return dir.resolve(safe + ".json");
    }

    public static void save(Path dir, Mind mind) throws IOException {
        Files.createDirectories(dir);
        Path target = file(dir, mind.name);
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, mind.toJson(), StandardCharsets.UTF_8);
        if (Files.exists(target))
            Files.copy(target, target.resolveSibling(target.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Читает память; при повреждении берёт копию; если памяти нет — рождается новая личность. */
    public static Mind load(Path dir, String name, long newSeed) {
        Path main = file(dir, name);
        for (Path f : new Path[]{main, main.resolveSibling(main.getFileName() + ".bak")}) {
            if (!Files.exists(f)) continue;
            try {
                return Mind.fromJson(name, Files.readString(f, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
                System.err.println("[LivingMind] повреждён файл памяти " + f + ": " + e);
                try { Files.copy(f, f.resolveSibling(f.getFileName() + ".corrupt"), StandardCopyOption.REPLACE_EXISTING); }
                catch (IOException ignored) { System.err.println("[LivingMind] не удалось отложить копию " + f); }
            }
        }
        return new Mind(name, newSeed);
    }
}
