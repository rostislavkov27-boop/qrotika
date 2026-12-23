package ru.livingmind.brain;

import java.util.*;

/** Проект дома. Полностью определяется зерном, поэтому стройка переживает перезапуск. */
public final class Blueprint {
    public enum Role { WALL, ROOF, WINDOW, DOOR, TABLE, CHEST, TORCH }
    public record Part(int x, int y, int z, Role role) {}

    public final int width, depth;
    public final List<Part> parts = new ArrayList<>();

    public Blueprint(long seed) {
        Random r = new Random(seed);
        width = 5 + r.nextInt(3);
        depth = 5 + r.nextInt(2);
        int door = 1 + r.nextInt(width - 2);
        int windowX = 1 + r.nextInt(width - 2);
        int windowZ = 1 + r.nextInt(depth - 2);
        for (int y = 0; y < 3; y++)
            for (int x = 0; x < width; x++)
                for (int z = 0; z < depth; z++) {
                    if (x != 0 && z != 0 && x != width - 1 && z != depth - 1) continue;
                    if (z == 0 && x == door && y < 2) continue;
                    boolean window = y == 1 && ((z == depth - 1 && x == windowX) || (x == 0 && z == windowZ));
                    parts.add(new Part(x, y, z, window ? Role.WINDOW : Role.WALL));
                }
        for (int x = 0; x < width; x++)
            for (int z = 0; z < depth; z++) parts.add(new Part(x, 3, z, Role.ROOF));
        parts.add(new Part(door, 0, 0, Role.DOOR));
        parts.add(new Part(1, 0, depth - 2, Role.TABLE));
        parts.add(new Part(width - 2, 0, depth - 2, Role.CHEST));
        parts.add(new Part(width - 2, 0, 1, Role.TORCH));
    }

    public long count(Role role) { return parts.stream().filter(p -> p.role() == role).count(); }
    public int planks() { return (int) (count(Role.WALL) + count(Role.ROOF)); }
}
