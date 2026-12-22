package ru.livingmind.brain;

import java.util.*;

/** Регрессионный планировщик: от желаемого назад к тому, что надо добыть и сделать. */
public final class Planner {
    public enum Kind { GATHER, CRAFT }
    public record Step(Kind kind, String item, int count) {
        public String describe() { return (kind == Kind.GATHER ? "добыть " : "сделать ") + Words.item(item) + " ×" + count; }
    }
    public record Recipe(int yield, Map<String, Integer> in, boolean table) {}

    public static final Map<String, Recipe> RECIPES = new HashMap<>();

    private static void recipe(String out, int yield, boolean table, Object... pairs) {
        Map<String, Integer> in = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) in.put((String) pairs[i], (Integer) pairs[i + 1]);
        RECIPES.put(out, new Recipe(yield, in, table));
    }

    static {
        recipe("planks", 4, false, "log", 1);
        recipe("stick", 4, false, "planks", 2);
        recipe("table", 1, false, "planks", 4);
        recipe("torch", 4, false, "coal", 1, "stick", 1);
        recipe("wood_pickaxe", 1, true, "planks", 3, "stick", 2);
        recipe("stone_pickaxe", 1, true, "cobble", 3, "stick", 2);
        recipe("stone_sword", 1, true, "cobble", 2, "stick", 1);
        recipe("door", 3, true, "planks", 6);
        recipe("fence", 3, true, "planks", 4, "stick", 2);
        recipe("chest", 1, true, "planks", 8);
    }

    private final Map<String, Integer> inv;
    private final List<Step> steps = new ArrayList<>();
    private boolean table;

    private Planner(Map<String, Integer> have, boolean tableNearby) {
        inv = new HashMap<>(have);
        table = tableNearby;
    }

    public static List<Step> plan(Map<String, Integer> want, Map<String, Integer> have, boolean tableNearby) {
        Planner p = new Planner(have, tableNearby);
        want.forEach(p::need);
        return p.steps;
    }

    private void need(String item, int n) {
        int available = inv.getOrDefault(item, 0);
        if (available >= n) { inv.put(item, available - n); return; }
        int missing = n - available;
        inv.put(item, 0);
        Recipe r = RECIPES.get(item);
        if (r == null) {
            if (!item.equals("log")) tool();
            gather(item, missing);
            return;
        }
        if (r.table() && !table) { need("table", 1); table = true; }
        int times = (missing + r.yield() - 1) / r.yield();
        // Порядок важен: сначала все доски для этого рецепта и его палок
        r.in().forEach((in, c) -> need(in, c * times));
        steps.add(new Step(Kind.CRAFT, item, times));
        inv.merge(item, times * r.yield() - missing, Integer::sum);
    }

    private void tool() {
        if (inv.getOrDefault("wood_pickaxe", 0) + inv.getOrDefault("stone_pickaxe", 0) > 0) return;
        need("wood_pickaxe", 1);
        inv.merge("wood_pickaxe", 1, Integer::sum); // инструмент не расходуется
    }

    private void gather(String item, int n) {
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.kind() == Kind.GATHER && s.item().equals(item)) {
                steps.set(i, new Step(Kind.GATHER, item, s.count() + n));
                return;
            }
        }
        steps.add(new Step(Kind.GATHER, item, n));
    }
}
