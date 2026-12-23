package ru.livingmind.brain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class MindStore {
    public static Path file(Path dir, String name) {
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
        if (!mind.memory.pending.isEmpty()) {
            Files.write(history(dir, mind.name), mind.memory.pending, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            mind.memory.pending.clear();
        }
    }

    private static Path history(Path dir, String name) {
        return dir.resolve(file(dir, name).getFileName().toString().replace(".json", ".history.log"));
    }

    public static java.util.List<String> search(Path dir, Mind mind, String query, int limit) throws IOException {
        java.util.List<String> stems = new java.util.ArrayList<>();
        for (String w : query.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
            if (w.length() >= 4) stems.add(w.substring(0, Math.max(4, w.length() - 2)));
        java.util.List<String> all = new java.util.ArrayList<>(), found = new java.util.ArrayList<>();
        Path h = history(dir, mind.name);
        if (Files.exists(h)) all.addAll(Files.readAllLines(h, StandardCharsets.UTF_8));
        all.addAll(mind.memory.pending);
        for (int i = all.size() - 1; i >= 0 && found.size() < limit; i--) {
            String line = all.get(i).toLowerCase(java.util.Locale.ROOT);
            if (!line.contains("помн") && stems.stream().anyMatch(line::contains)) found.add(all.get(i));
        }
        return found;
    }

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
