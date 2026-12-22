import java.nio.file.*;
import java.util.*;
import ru.livingmind.brain.*;

public class BrainTest {
    static int passed;
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }

    /** Выполняет план на виртуальном инвентаре и проверяет, что ни один шаг не берёт лишнего. */
    static Map<String, Integer> simulate(List<Planner.Step> steps, Map<String, Integer> start, boolean table) {
        Map<String, Integer> inv = new HashMap<>(start);
        for (Planner.Step s : steps) {
            if (s.kind() == Planner.Kind.GATHER) {
                if (!s.item().equals("log"))
                    check(inv.getOrDefault("wood_pickaxe", 0) + inv.getOrDefault("stone_pickaxe", 0) > 0, "добыча без кирки");
                inv.merge(s.item(), s.count(), Integer::sum);
                continue;
            }
            Planner.Recipe r = Planner.RECIPES.get(s.item());
            if (r.table() && !table) {
                check(inv.getOrDefault("table", 0) > 0, "нет верстака для " + s.item());
                inv.merge("table", -1, Integer::sum);
                table = true;
            }
            r.in().forEach((k, v) -> {
                inv.merge(k, -v * s.count(), Integer::sum);
                check(inv.get(k) >= 0, "не хватило " + k + " для " + s.item() + " в " + steps);
            });
            inv.merge(s.item(), r.yield() * s.count(), Integer::sum);
        }
        return inv;
    }

    static Percept calm() {
        Percept p = new Percept();
        p.time = 1000;
        return p;
    }

    public static void main(String[] args) throws Exception {
        // Планировщик: каждый рецепт с нуля и с разными остатками
        Random rnd = new Random(1);
        for (int i = 0; i < 2000; i++) {
            Map<String, Integer> have = new HashMap<>(), want = new LinkedHashMap<>();
            List<String> ids = new ArrayList<>(Planner.RECIPES.keySet());
            ids.add("log"); ids.add("cobble");
            Collections.sort(ids);
            for (String id : ids) if (rnd.nextInt(4) == 0) have.put(id, rnd.nextInt(6));
            for (int w = 0; w < 3; w++) want.put(ids.get(rnd.nextInt(ids.size())), 1 + rnd.nextInt(20));
            Map<String, Integer> end = simulate(Planner.plan(want, have, false), have, false);
            want.forEach((k, v) -> check(end.getOrDefault(k, 0) >= v || k.equals("table") || k.equals("planks")
                    || k.equals("stick") || k.equals("log") || k.equals("cobble") || k.equals("coal")
                    || k.equals("wood_pickaxe"), "цель не достигнута: " + k));
        }

        // Проект дома
        for (long seed = 0; seed < 200; seed++) {
            Blueprint b = new Blueprint(seed);
            check(b.count(Blueprint.Role.DOOR) == 1, "одна дверь");
            check(b.count(Blueprint.Role.ROOF) == (long) b.width * b.depth, "крыша целиком");
            Set<String> cells = new HashSet<>();
            for (Blueprint.Part part : b.parts) check(cells.add(part.x() + ":" + part.y() + ":" + part.z()), "детали не пересекаются");
        }

        // Решения
        Mind m = new Mind("Искра", 42);
        check(m.think(calm()) != Goal.IDLE, "сам находит занятие");
        Percept danger = calm(); danger.threats = 1; danger.threatDistance = 4; danger.health = 4;
        check(m.think(danger) == Goal.FLEE, "раненый убегает");
        Percept hungry = calm(); hungry.hunger = 6; hungry.inv.put("food", 2);
        check(m.think(hungry) == Goal.EAT, "голодный ест");
        hungry.inv.clear();
        check(m.think(hungry) == Goal.FIND_FOOD, "без еды ищет её");

        Percept creeper = calm(); creeper.threats = 1; creeper.threatDistance = 10; creeper.creeper = true;
        creeper.inv.put("stone_sword", 1);
        check(m.think(creeper) == Goal.FLEE, "от крипера всегда отходит");

        // Ошибки: неудачное занятие временно откладывается
        Mind n = new Mind("Б", 7);
        Goal first = n.think(calm());
        n.result(first, false, "нет пути", 1000);
        check(n.think(calm()) != first, "не повторяет неудачу сразу");
        n.experience.record("stone:surface", false, "нет камня", 0);
        check(n.experience.best("stone:surface", "stone:dig", 10).equals("stone:dig"), "выбирает другой способ");

        // Разговор
        Mind t = new Mind("Тео", 3);
        Percept p = calm(); p.playerPosition = "10,64,10"; p.health = 20;
        t.think(p);
        check(t.hear("Игрок", "Привет, чем занимаешься?", true, p).startsWith("Сейчас"), "статус");
        check(t.hear("Игрок", "Построй себе дом", true, p).startsWith("Хорошая"), "дом");
        check(t.order == Goal.BUILD_HOUSE, "приказ принят");
        check(t.hear("Игрок", "построй его рядом с моим домом", true, p).contains("это мой дом"), "спрашивает, где дом");
        t.hear("Игрок", "Это мой дом", true, p);
        t.hear("Игрок", "построй его рядом с моим домом", true, p);
        check("10,64,10".equals(t.memory.fact("buildAnchor")), "контекст «его»");
        t.hear("Игрок", "Пойдём исследовать пещеру", true, p);
        check(t.order == Goal.FOLLOW, "в пещеру вместе");
        t.hear("Игрок", "стоп", true, p);
        check(t.order == null, "отмена");
        check(t.hear("Игрок", "ребята, кто куда", false, p) == null, "чужой разговор игнорирует");

        // Память переживает перезапуск
        Path dir = Files.createTempDirectory("lm");
        MindStore.save(dir, t);
        Mind back = MindStore.load(dir, "Тео", 999);
        check(back.seed == 3 && back.memory.size() == t.memory.size(), "личность и эпизоды");
        check("10,64,10".equals(back.memory.fact("playerHome")), "факты");
        check(back.toJson().equals(t.toJson()), "полное совпадение");
        MindStore.save(dir, t);
        Files.writeString(MindStore.file(dir, "Тео"), "{broken");
        check(MindStore.load(dir, "Тео", 999).seed == 3, "восстановление из копии");

        // Сквозной сценарий: от пустых карманов до материалов на дом
        Mind h = new Mind("Д", 5);
        Percept q = calm();
        h.command(Goal.BUILD_HOUSE, q);
        Map<String, Integer> end = simulate(h.plan(Goal.BUILD_HOUSE, q), q.inv, false);
        check(end.get("planks") >= h.blueprint().planks() && end.get("door") >= 1, "материалы на дом");

        System.out.println("OK, проверок пройдено: " + passed);
    }
}
