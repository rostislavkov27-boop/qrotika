package ru.livingmind.brain;

import java.util.*;

/**
 * A* по блочному миру: идти, прыгать на блок, спускаться, копать проход и лестницу,
 * строить столб под собой и мостик, лезть по лестнице. Координата узла — это блок, где находятся ноги.
 */
public final class PathFinder {
    public enum Cell { AIR, SOLID, PROTECTED, WATER, DANGER, LADDER }
    public enum Move { WALK, UP, DOWN, PILLAR, BRIDGE, CLIMB }

    public interface World {
        Cell cell(int x, int y, int z);
        /** Сколько тиков ломать природный блок; отрицательное число — нечем. */
        double digTicks(int x, int y, int z);
    }

    public record Pos(int x, int y, int z) {
        public Pos add(int dx, int dy, int dz) { return new Pos(x + dx, y + dy, z + dz); }
    }

    /** dig — что сломать перед шагом; place — куда поставить блок (или null). */
    public record Step(Move move, Pos to, List<Pos> dig, Pos place) {}

    public record Result(List<Step> steps, boolean complete) {}

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int MAX_DROP = 3;

    private static final class Node implements Comparable<Node> {
        final Pos pos;
        Node parent;
        Step step;
        double g, f;
        int placed; // сколько блоков потрачено по пути сюда
        Map<Pos, Cell> changes = Map.of(); // что уже сломано и поставлено по пути сюда
        Node(Pos pos) { this.pos = pos; }
        @Override public int compareTo(Node o) { return Double.compare(f, o.f); }
    }

    private final World world;
    private final int blocks;

    private Map<Pos, Cell> changes = Map.of();

    private PathFinder(World world, int blocks) {
        this.world = world;
        this.blocks = blocks;
    }

    /** reach: на сколько блоков по горизонтали и вертикали можно не дойти до цели. */
    public static Result find(World world, Pos start, Pos goal, int reach, int blocks, int maxNodes) {
        return new PathFinder(world, blocks).search(start, goal, reach, maxNodes);
    }

    private static double estimate(Pos a, Pos b) {
        int dx = Math.abs(a.x - b.x), dz = Math.abs(a.z - b.z);
        return Math.max(dx, dz) + 0.41 * Math.min(dx, dz) + Math.abs(a.y - b.y) * 1.5;
    }

    private static boolean reached(Pos p, Pos goal, int reach) {
        return Math.abs(p.x - goal.x) <= reach && Math.abs(p.z - goal.z) <= reach && Math.abs(p.y - goal.y) <= reach;
    }

    private Result search(Pos start, Pos goal, int reach, int maxNodes) {
        PriorityQueue<Node> open = new PriorityQueue<>();
        Map<Pos, Double> best = new HashMap<>();
        Node first = new Node(start);
        first.f = estimate(start, goal);
        open.add(first);
        best.put(start, 0.0);
        Node closest = first;
        int visited = 0;
        while (!open.isEmpty() && visited++ < maxNodes) {
            Node n = open.poll();
            if (n.g > best.getOrDefault(n.pos, Double.MAX_VALUE)) continue;
            if (reached(n.pos, goal, reach)) return new Result(unwind(n), true);
            if (estimate(n.pos, goal) < estimate(closest.pos, goal)) closest = n;
            changes = n.changes;
            for (Node next : neighbours(n)) {
                if (next.g >= best.getOrDefault(next.pos, Double.MAX_VALUE)) continue;
                best.put(next.pos, next.g);
                next.f = next.g + estimate(next.pos, goal);
                open.add(next);
            }
        }
        return new Result(unwind(closest), false);
    }

    private static List<Step> unwind(Node n) {
        LinkedList<Step> out = new LinkedList<>();
        for (; n.parent != null; n = n.parent) out.addFirst(n.step);
        return out;
    }

    private Cell cell(Pos p) {
        Cell changed = changes.get(p);
        return changed != null ? changed : world.cell(p.x, p.y, p.z);
    }
    private boolean floor(Pos p) { Cell c = cell(p); return c == Cell.SOLID || c == Cell.PROTECTED; }
    private boolean open(Pos p) { Cell c = cell(p); return c == Cell.AIR || c == Cell.LADDER || c == Cell.WATER; }

    /** Освободить клетку: 0 если свободна, цена копания, или -1 если нельзя. */
    private double clear(Pos p, List<Pos> dig) {
        Cell c = cell(p);
        if (open(p)) return 0;
        if (c != Cell.SOLID) return -1;
        // Не вскрываем воду и лаву
        for (Pos q : new Pos[]{p.add(0, 1, 0), p.add(1, 0, 0), p.add(-1, 0, 0), p.add(0, 0, 1), p.add(0, 0, -1)}) {
            Cell n = cell(q);
            if (n == Cell.WATER || n == Cell.DANGER) return -1;
        }
        double ticks = world.digTicks(p.x, p.y, p.z);
        if (ticks < 0) return -1;
        dig.add(p);
        return 1 + ticks / 10;
    }

    private void add(List<Node> out, Node from, Move move, Pos to, List<Pos> dig, Pos place, double cost) {
        Node n = new Node(to);
        n.parent = from;
        n.step = new Step(move, to, dig, place);
        n.g = from.g + cost;
        n.placed = from.placed + (place == null ? 0 : 1);
        n.changes = from.changes;
        if (!dig.isEmpty() || place != null) {
            n.changes = new HashMap<>(from.changes);
            for (Pos d : dig) n.changes.put(d, Cell.AIR);
            if (place != null) n.changes.put(place, Cell.SOLID);
        }
        if (n.placed <= blocks) out.add(n);
    }

    private List<Node> neighbours(Node n) {
        List<Node> out = new ArrayList<>();
        Pos p = n.pos;
        boolean swimming = cell(p) == Cell.WATER, onLadder = cell(p) == Cell.LADDER;
        for (int[] d : SIDES) {
            Pos side = p.add(d[0], 0, d[1]);
            // вровень
            List<Pos> dig = new ArrayList<>();
            double a = clear(side, dig), b = a < 0 ? -1 : clear(side.add(0, 1, 0), dig);
            if (a >= 0 && b >= 0) {
                Pos under = side.add(0, -1, 0);
                if (floor(under) || cell(side) == Cell.WATER || cell(side) == Cell.LADDER) {
                    add(out, n, Move.WALK, side, dig, null, (cell(side) == Cell.WATER ? 2.5 : 1) + a + b);
                } else if (cell(under) != Cell.DANGER || blocks > n.placed) {
                    // обрыв: спрыгнуть, если невысоко, иначе перекинуть мостик
                    for (int k = 1; k <= MAX_DROP; k++) {
                        Pos land = side.add(0, -k, 0);
                        if (!open(land)) break;
                        if (floor(land.add(0, -1, 0)) || cell(land) == Cell.WATER) {
                            add(out, n, Move.DOWN, land, new ArrayList<>(dig), null, 1 + 0.4 * k + a + b);
                            break;
                        }
                    }
                    add(out, n, Move.BRIDGE, side, dig, under, 6 + a + b);
                }
            }
            // прыжок на блок выше (или ступенька вверх, которую надо прокопать)
            if (floor(side) && (floor(p.add(0, -1, 0)) || swimming)) {
                List<Pos> up = new ArrayList<>();
                double head = clear(p.add(0, 2, 0), up);
                double f = head < 0 ? -1 : clear(side.add(0, 1, 0), up);
                double g = f < 0 ? -1 : clear(side.add(0, 2, 0), up);
                if (g >= 0) add(out, n, Move.UP, side.add(0, 1, 0), up, null, 2 + head + f + g);
            }
            // ступенька вниз
            Pos low = side.add(0, -1, 0);
            if (floor(low) && floor(low.add(0, -1, 0))) {
                List<Pos> down = new ArrayList<>();
                double x = clear(side.add(0, 1, 0), down);
                double y = x < 0 ? -1 : clear(side, down);
                double z = y < 0 ? -1 : clear(low, down);
                if (z >= 0) add(out, n, Move.DOWN, low, down, null, 2 + x + y + z);
            }
        }
        // по диагонали, только по ровному и когда оба угла свободны
        for (int dx = -1; dx <= 1; dx += 2)
            for (int dz = -1; dz <= 1; dz += 2) {
                Pos t = p.add(dx, 0, dz);
                if (free(t) && floor(t.add(0, -1, 0)) && free(p.add(dx, 0, 0)) && free(p.add(0, 0, dz)))
                    add(out, n, Move.WALK, t, new ArrayList<>(), null, 1.42);
            }
        // столб: подпрыгнуть и поставить блок под себя
        if (!swimming && !onLadder && floor(p.add(0, -1, 0))) {
            List<Pos> dig = new ArrayList<>();
            double head = clear(p.add(0, 2, 0), dig);
            if (head >= 0) add(out, n, Move.PILLAR, p.add(0, 1, 0), dig, p, 5 + head);
        }
        // лестницы и лианы, всплытие в воде
        for (int dy : new int[]{1, -1}) {
            Pos t = p.add(0, dy, 0);
            boolean climb = onLadder && open(t) && open(t.add(0, 1, 0)) || cell(t) == Cell.LADDER;
            boolean swim = swimming && open(t);
            if (climb || swim) add(out, n, Move.CLIMB, t, new ArrayList<>(), null, 1.6);
        }
        return out;
    }

    private boolean free(Pos p) { return open(p) && open(p.add(0, 1, 0)) && cell(p) != Cell.WATER; }
}
