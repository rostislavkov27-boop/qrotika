package ru.livingmind.brain;

import java.util.*;

/** Проект постройки. Полностью определяется описанием, поэтому стройка переживает перезапуск. */
public final class Blueprint {
    public enum Role {
        FLOOR, CORNER, WALL, ROOF, WINDOW, DOOR, TABLE, CHEST, FURNACE, TORCH;
        public boolean structural() { return this == FLOOR || this == CORNER || this == WALL || this == ROOF; }
        public boolean optional() { return this == TABLE || this == TORCH || this == FURNACE; }
    }

    public record Part(int x, int y, int z, Role role) {}

    public final int width, depth, height;
    public final List<Part> parts = new ArrayList<>();
    private final Set<String> used = new HashSet<>();

    private void add(int x, int y, int z, Role role) {
        if (used.add(x + ":" + y + ":" + z)) parts.add(new Part(x, y, z, role));
    }

    public Blueprint(BuildSpec s) {
        width = s.width();
        depth = s.depth();
        height = s.height();
        Random r = new Random(s.seed());
        int door = width / 2;
        for (int x = 0; x < width; x++)
            for (int z = 0; z < depth; z++) add(x, -1, z, Role.FLOOR);
        int spacing = s.bigWindows() ? 2 : 3 + r.nextInt(2);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                for (int z = 0; z < depth; z++) {
                    boolean onX = x == 0 || x == width - 1, onZ = z == 0 || z == depth - 1;
                    if (!onX && !onZ) continue;
                    if (z == 0 && x == door && y < 2) continue;
                    if (onX && onZ) { add(x, y, z, Role.CORNER); continue; }
                    int along = onZ ? x : z, length = onZ ? width : depth;
                    boolean row = y % 3 == 1 || (s.bigWindows() && y % 3 == 2 && y < height - 1);
                    boolean window = row && along > 1 && along < length - 2 && (along - 2) % spacing == 0;
                    if (length <= 6) window = row && along == length / 2;
                    if (z == 0 && Math.abs(x - door) < 2) window = false;
                    add(x, y, z, window ? Role.WINDOW : Role.WALL);
                }
        roof(s);
        add(door, 0, 0, Role.DOOR);
        // Большой дом делится перегородкой на две комнаты
        if (width >= 10 && !s.tower()) {
            int wall = width * 2 / 3;
            for (int z = 1; z < depth - 1; z++)
                for (int y = 0; y < height; y++)
                    if (!(z == depth / 2 && y < 2)) add(wall, y, z, Role.WALL);
        }
        add(1, 0, depth - 2, Role.TABLE);
        add(width - 2, 0, depth - 2, Role.CHEST);
        add(1, 0, depth - 3 > 0 ? depth - 3 : 1, Role.FURNACE);
        add(width - 2, 0, 1, Role.TORCH);
    }

    private void roof(BuildSpec s) {
        int y = height;
        if (s.roof() == BuildSpec.Roof.FLAT) {
            for (int x = 0; x < width; x++)
                for (int z = 0; z < depth; z++) add(x, y, z, Role.ROOF);
            if (s.tower()) // зубцы
                for (int x = 0; x < width; x += 2)
                    for (int z = 0; z < depth; z += 2)
                        if (x == 0 || z == 0 || x == width - 1 || z == depth - 1) add(x, y + 1, z, Role.ROOF);
            return;
        }
        boolean pyramid = s.roof() == BuildSpec.Roof.PYRAMID;
        for (int i = 0; i * 2 < depth && (!pyramid || i * 2 < width); i++) {
            int x0 = pyramid ? i : 0, x1 = pyramid ? width - 1 - i : width - 1, z0 = i, z1 = depth - 1 - i;
            for (int x = x0; x <= x1; x++) { add(x, y + i, z0, Role.ROOF); add(x, y + i, z1, Role.ROOF); }
            if (pyramid)
                for (int z = z0; z <= z1; z++) { add(x0, y + i, z, Role.ROOF); add(x1, y + i, z, Role.ROOF); }
            else
                for (int z = z0 + 1; z < z1; z++) { add(0, y + i, z, Role.WALL); add(width - 1, y + i, z, Role.WALL); }
            // последнее кольцо закрываем сплошь, чтобы не осталось щелей
            boolean last = (i + 1) * 2 >= depth || pyramid && (i + 1) * 2 >= width;
            if (last)
                for (int x = x0; x <= x1; x++)
                    for (int z = z0; z <= z1; z++) add(x, y + i, z, Role.ROOF);
            else // нахлёст, чтобы ступени крыши соединялись
                for (int x = x0 + (pyramid ? 1 : 0); x <= x1 - (pyramid ? 1 : 0); x++) { add(x, y + i, z0 + 1, Role.ROOF); add(x, y + i, z1 - 1, Role.ROOF); }
        }
    }

    public long count(Role role) { return parts.stream().filter(p -> p.role() == role).count(); }

    /** Сколько строительных блоков на стены, углы и крышу (пол кладётся только в ямы под домом). */
    public int blocks() { return (int) (count(Role.WALL) + count(Role.ROOF) + count(Role.CORNER)); }
}
