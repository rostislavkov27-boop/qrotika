import java.nio.file.*;
import java.util.*;
import ru.livingmind.brain.*;
import ru.livingmind.brain.PathFinder.*;

public class BrainTest {
    static int passed;
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }

    /** Выполняет план на виртуальном инвентаре и проверяет, что ни один шаг не берёт лишнего. */
    static Map<String, Integer> simulate(List<Planner.Step> steps, Map<String, Integer> start, boolean table) {
        Map<String, Integer> inv = new HashMap<>(start);
        boolean furnace = false;
        for (Planner.Step s : steps) {
            if (s.kind() == Planner.Kind.GATHER) {
                int stone = inv.getOrDefault("stone_pickaxe", 0) + inv.getOrDefault("iron_pickaxe", 0);
                if (s.item().equals("cobble") || s.item().equals("coal"))
                    check(stone + inv.getOrDefault("wood_pickaxe", 0) > 0, "добыча без кирки");
                if (s.item().equals("raw_iron")) check(stone > 0, "железо без каменной кирки");
                inv.merge(s.item(), s.count(), Integer::sum);
                continue;
            }
            Planner.Recipe r = Planner.RECIPES.get(s.item());
            if (r.table() && !table) { use(inv, "table", 1, steps); table = true; }
            if (r.smelt()) {
                if (!furnace) { use(inv, "furnace", 1, steps); furnace = true; }
                if (inv.getOrDefault("coal", 0) >= Planner.coalFor(s.count())) use(inv, "coal", Planner.coalFor(s.count()), steps);
                else use(inv, "planks", Planner.planksFor(s.count()), steps);
            }
            r.in().forEach((k, v) -> use(inv, k, v * s.count(), steps));
            inv.merge(s.item(), r.yield() * s.count(), Integer::sum);
        }
        return inv;
    }

    static void use(Map<String, Integer> inv, String k, int n, List<Planner.Step> steps) {
        inv.merge(k, -n, Integer::sum);
        check(inv.get(k) >= 0, "не хватило " + k + " в " + steps);
    }

    static String say(Mind m, String text, Percept p) {
        String reply = m.hear("Игрок", text, p).text();
        m.spoke(reply);
        return reply;
    }

    static Percept calm() {
        Percept p = new Percept();
        p.time = 1000;
        return p;
    }

    static PathFinder.Pos at(int x, int y, int z) { return new PathFinder.Pos(x, y, z); }

    static WorldSim.Run solve(WorldSim w, PathFinder.Pos from, PathFinder.Pos to, int reach, int blocks, String what) {
        WorldSim.Run r = w.walk(from, to, reach, blocks);
        check(r.error == null, what + ": " + r.error);
        check(r.complete, what + ": путь не найден, дошёл до " + r.end);
        System.out.println("  + " + what + " (сломано " + r.dug + ", поставлено " + r.placed + ")");
        return r;
    }

    static void navigation() {
        System.out.println("Навигация в симуляторе:");
        solve(new WorldSim(), at(0, 0, 0), at(12, 0, 9), 0, 0, "ровное поле");

        WorldSim wall = new WorldSim();
        wall.fill(5, 0, -30, 5, 4, 30, PathFinder.Cell.SOLID);
        check(solve(wall, at(0, 0, 0), at(10, 0, 0), 0, 0, "земляная стена: прокопаться").dug > 0, "копал");

        WorldSim fence = new WorldSim();
        fence.fill(5, 0, -40, 5, 2, 40, PathFinder.Cell.PROTECTED);
        WorldSim.Run over = solve(fence, at(0, 0, 0), at(10, 0, 0), 0, 16, "чужая стена: перебраться, не ломая");
        check(over.dug == 0 && over.placed >= 2, "построил ступени, стену не тронул");

        WorldSim pit = new WorldSim();
        pit.ground = 10;
        pit.fill(0, 5, 0, 0, 9, 0, PathFinder.Cell.AIR);
        solve(pit, at(0, 5, 0), at(6, 10, 0), 0, 0, "яма 5 блоков без материалов: прокопать лестницу");

        WorldSim hard = new WorldSim();
        hard.ground = 10;
        hard.groundKind = PathFinder.Cell.PROTECTED;
        hard.fill(0, 5, 0, 0, 9, 0, PathFinder.Cell.AIR);
        check(solve(hard, at(0, 5, 0), at(4, 10, 0), 0, 12, "яма в неломаемых стенах: столб из блоков").placed >= 3, "строил столб");
        hard.fill(0, 5, 0, 0, 30, 0, PathFinder.Cell.AIR);
        WorldSim stuck = new WorldSim();
        stuck.ground = 10;
        stuck.groundKind = PathFinder.Cell.PROTECTED;
        stuck.fill(0, 5, 0, 0, 9, 0, PathFinder.Cell.AIR);
        WorldSim.Run none = stuck.walk(at(0, 5, 0), at(4, 10, 0), 0, 0);
        check(!none.complete && none.error == null, "без блоков и без копания честно сообщает, что пути нет");

        WorldSim cave = new WorldSim();
        cave.ground = 20;
        cave.fill(-3, 4, -3, 3, 7, 3, PathFinder.Cell.AIR);
        solve(cave, at(0, 4, 0), at(0, 20, 14), 2, 0, "пещера на глубине 16: лестница наверх");

        WorldSim lava = new WorldSim();
        lava.fill(4, -1, -3, 4, -1, 3, PathFinder.Cell.DANGER);
        solve(lava, at(0, 0, 0), at(8, 0, 0), 0, 0, "лава на пути: обойти");

        WorldSim gap = new WorldSim();
        gap.fill(3, -8, -30, 4, -1, 30, PathFinder.Cell.AIR);
        check(solve(gap, at(0, 0, 0), at(8, 0, 0), 0, 8, "пропасть: перекинуть мостик").placed >= 2, "мостик");

        WorldSim ladder = new WorldSim();
        ladder.fill(2, 0, -5, 8, 5, 5, PathFinder.Cell.PROTECTED);
        ladder.fill(1, 0, 0, 1, 5, 0, PathFinder.Cell.LADDER);
        check(solve(ladder, at(0, 0, 0), at(4, 6, 0), 0, 0, "подняться по лестнице").placed == 0, "без блоков");

        WorldSim closed = new WorldSim();
        closed.fill(-2, 0, -2, 2, 2, 2, PathFinder.Cell.SOLID);
        closed.fill(-1, 0, -1, 1, 2, 1, PathFinder.Cell.AIR);
        solve(closed, at(0, 0, 0), at(9, 0, 0), 0, 0, "замурован в коробке: выкопаться");
    }

    static void combat() {
        Percept p = calm();
        p.enemies.add("zombie"); p.threats = 1; p.threatDistance = 5;
        check(!Combat.shouldRetreat(p, 0.8, false), "один зомби не повод убегать даже без оружия");
        p.weaponDamage = 5; p.armor = 6; p.enemies.add("skeleton"); p.enemies.add("spider");
        check(!Combat.shouldRetreat(p, 0.5, false), "вооружённый держится против троих");
        p.health = 5;
        check(Combat.shouldRetreat(p, 0.2, false), "при смерти отступает");
        p.health = 20; p.enemies.clear(); p.enemies.add("warden");
        check(Combat.shouldRetreat(p, 0.1, false), "от хранителя уходит");
    }

    static String kinds(String text) {
        return Orders.parse(text).stream().map(j -> j.kind + (j.target.isEmpty() || j.kind == Job.Kind.BUILD ? "" : " " + j.target)).toList().toString();
    }

    static void orders() {
        check(kinds("возьми топор и наруби дерева").equals("[EQUIP axe, WOOD log]"), kinds("возьми топор и наруби дерева"));
        check(kinds("Эйрон, убей овцу").equals("[HUNT sheep]"), "овца");
        check(kinds("добудь еду").equals("[HUNT, COOK]"), "еда: " + kinds("добудь еду"));
        check(kinds("построй большой дом из камня с острой крышей и большими окнами").equals("[BUILD]"), "пожелания не дробятся: " + kinds("построй большой дом из камня с острой крышей и большими окнами"));
        check(kinds("наруби 30 дерева, потом построй дом и дай мне еды").equals("[WOOD log, BUILD, GIVE food]"), kinds("наруби 30 дерева, потом построй дом и дай мне еды"));
        for (String talk : new String[]{"привет", "почему ты не рубишь дрова", "как дела?", "расскажи про овцу"})
            check(Orders.parse(talk).isEmpty(), "болтовня не команда: " + talk);
        Talk.Answer a = Talk.split("Сделаю. [PLAN: WOOD 10; HUNT sheep 2; COOK; FORMAT c]");
        check(a.jobs().size() == 3 && a.text().equals("Сделаю."), "план от модели");

        // Выполнение по шагам с проверкой результата
        Mind m = new Mind("Эйрон", 9);
        Percept p = calm();
        m.think(p);
        m.hear("Игрок", "возьми топор и наруби 5 дерева", p);
        check(m.order == Goal.EQUIP, "сначала топор");
        p.inv.put("axe", 1); p.time += 10; m.think(p);
        check(m.order == Goal.STOCK_WOOD, "потом дерево");
        check(m.drainMessages().get(0).startsWith("Готово"), "отчитался");
        p.inv.put("log", 5); p.time += 10; m.think(p);
        check(m.job() == null && m.order == null, "всё выполнено");

        m.hear("Игрок", "убей овцу", p);
        m.killed("cow");
        p.time += 10; m.think(p);
        check(m.order == Goal.HUNT, "корова не считается");
        m.killed("sheep"); p.time += 10; m.think(p);
        check(m.job() == null, "овца добыта");

        m.hear("Игрок", "убей свинью", p);
        for (int i = 0; i < 3; i++) m.result(Goal.HUNT, false, "рядом нет свиней", p.time);
        check(m.job() == null && String.join(" ", m.drainMessages()).contains("рядом нет свиней"), "объясняет причину и не зацикливается");

        m.hear("Игрок", "наруби дерева и приготовь мясо", p);
        Mind back = Mind.fromJson("Эйрон", m.toJson());
        check(back.job() != null && back.job().kind == Job.Kind.WOOD, "план переживает перезапуск");
    }

    public static void main(String[] args) throws Exception {
        // Планировщик: каждый рецепт с нуля и с разными остатками
        Random rnd = new Random(1);
        for (int i = 0; i < 2000; i++) {
            Map<String, Integer> have = new HashMap<>(), want = new LinkedHashMap<>();
            List<String> ids = new ArrayList<>(Planner.RECIPES.keySet());
            ids.add("log"); ids.add("cobble"); ids.add("raw_iron"); ids.add("wheat"); ids.add("raw_meat");
            Collections.sort(ids);
            for (String id : ids) if (rnd.nextInt(4) == 0) have.put(id, rnd.nextInt(6));
            for (int w = 0; w < 3; w++) want.put(ids.get(rnd.nextInt(ids.size())), 1 + rnd.nextInt(20));
            Map<String, Integer> end = simulate(Planner.plan(want, have, false), have, false);
            want.forEach((k, v) -> check(end.getOrDefault(k, 0) >= v || Set.of("table", "furnace", "planks", "stick", "log",
                    "cobble", "coal", "wood_pickaxe", "stone_pickaxe", "iron_ingot", "raw_iron", "wheat", "raw_meat").contains(k), "цель не достигнута: " + k));
        }

        // Проекты домов: разные, крыша без дыр, детали не пересекаются
        Set<String> variety = new HashSet<>();
        for (long seed = 0; seed < 300; seed++) {
            String[] wishes = {"", "большой дом", "маленький", "башню", "9 на 7 с двускатной крышей", "огромный из камня", "дом 4 на 4 пирамидой"};
            BuildSpec spec = BuildSpec.fromWishes(wishes[(int) (seed % wishes.length)], seed);
            check(BuildSpec.decode(spec.encode()).equals(spec), "сохранение проекта");
            Blueprint b = new Blueprint(spec);
            check(b.count(Blueprint.Role.DOOR) == 1, "одна дверь");
            Set<String> cells = new HashSet<>(), columns = new HashSet<>();
            for (Blueprint.Part part : b.parts) {
                check(cells.add(part.x() + ":" + part.y() + ":" + part.z()), "детали не пересекаются");
                if (part.role() == Blueprint.Role.ROOF) columns.add(part.x() + ":" + part.z());
            }
            check(columns.size() == spec.width() * spec.depth(), "крыша закрывает весь дом: " + spec.describe() + " " + columns.size());
            variety.add(b.parts.toString());
        }
        check(variety.size() > 50, "дома разные: " + variety.size());
        BuildSpec big = BuildSpec.fromWishes("построй большой дом из камня", 1);
        check(big.width() >= 11 && big.material().equals("stone"), "большой каменный");
        BuildSpec sized = BuildSpec.fromWishes("дом 9 на 7 на 5 с плоской крышей", 1);
        check(sized.width() == 9 && sized.depth() == 7 && sized.height() == 5 && sized.roof() == BuildSpec.Roof.FLAT, "заданные размеры");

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
        check(m.think(creeper) != Goal.FLEE, "с мечом и здоровый крипера не боится");

        // Решения не скачут: начатое не бросается ради чуть лучшего
        Mind s = new Mind("С", 11);
        Percept q0 = calm();
        Goal started = s.think(q0);
        int changes = 0;
        for (int tick = 10; tick < 300; tick += 10) {
            Percept q1 = calm(); q1.time = 1000 + tick; q1.playerNear = tick % 40 == 0; q1.night = false;
            if (s.think(q1) != started) changes++;
        }
        check(changes == 0, "не меняет занятие каждую секунду: " + changes);
        Percept alarm = calm(); alarm.time = 1310; alarm.threats = 1; alarm.threatDistance = 5; alarm.health = 4;
        check(s.think(alarm) == Goal.FLEE, "но на опасность реагирует сразу");

        // Очередь чата: порядок и задержка
        ReplyQueue<String> rq = new ReplyQueue<>();
        rq.add("первый", 100, 40);
        rq.add("второй", 101, 10);
        check(rq.take(100).isEmpty() && rq.take(139).isEmpty(), "не раньше срока");
        check(rq.take(140).equals(List.of("первый")), "сначала первый");
        check(rq.take(147).isEmpty() && rq.take(148).equals(List.of("второй")), "порядок сохранён");

        // Окно: вкладки получают данные
        Mind.Panel panel = s.panel(calm());
        check(panel.info().contains("# Потребности") && panel.memory().contains("# Последние события"), "вкладки");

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
        check(say(t, "чем занимаешься?", p).startsWith("Сейчас"), "статус");
        check(say(t, "Построй себе дом", p).contains("построить: "), "дом");
        check(t.order == Goal.BUILD_HOUSE, "приказ принят");
        say(t, "Это мой дом", p);
        say(t, "построй его рядом с моим домом", p);
        check("10,64,10".equals(t.memory.fact("buildAnchor")), "контекст «его»");
        say(t, "пойдём за мной в пещеру", p);
        check(t.order == Goal.FOLLOW, "в пещеру вместе");
        say(t, "стоп", p);
        check(t.order == null, "отмена");
        for (String any : new String[]{"привет", "как дела?", "а что ты думаешь о космосе", "хаха", "мне грустно", "расскажи шутку", "пока", "??", ""})
            check(!say(t, any, p).isBlank() && t.hear("Игрок", any, p).free(), "отвечает на всё: " + any);
        check(!t.hear("Игрок", "следуй за мной", p).free(), "команды не уходят в модель");
        say(t, "меня зовут Саша", p);
        say(t, "я люблю строить замки", p);
        say(t, "запомни что пароль от двери это кнопка", p);
        check(say(t, "как меня зовут?", p).contains("Саша"), "имя");
        check(say(t, "что ты знаешь обо мне", p).contains("замки"), "интересы");
        t.memory.learn("место уголь", "5,60,5");
        check(say(t, "где ты видел уголь?", p).contains("5,60,5"), "место");
        say(t, "потанцуй", p);
        check(t.gesture == Chat.Intent.DANCE, "жест");
        p.inv.put("food", 3);
        say(t, "дай мне еды", p);
        check(t.order == Goal.GIVE, "поделиться");
        t.command(null, p);

        t.history = q -> List.of("день 1: мы видели кита");
        check(say(t, "помнишь про кита?", p).contains("мы видели кита"), "вспоминает по запросу");

        // Ответ модели
        Talk.Answer a = Talk.split("<think>..</think>Иду!\n[ACTION:FOLLOW]");
        check(a.text().equals("Иду!") && a.action() == Chat.Intent.FOLLOW, "метка действия");
        check(Talk.split("ок [ACTION:MY_HOME]").action() == null && Talk.split("[ACTION:FORMAT_DISK] да").action() == null, "чужие действия отклонены");
        check(Talk.system(t, p, "Игрок", List.of()).contains("Тео"), "подсказка модели");

        // Инициатива
        Chatter ch = new Chatter();
        Percept day = calm();
        check(ch.remark(day, "normal") == null, "молчит при появлении");
        Percept night = calm(); night.night = true; night.time = 2000;
        check("remark_night".equals(ch.remark(night, "normal")), "замечает ночь");

        // Модель: поддельный сервер вместо настоящих сервисов
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            String body = new String(x.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            String path = x.getRequestURI().getPath();
            int code = body.contains("\"think\"") ? 400 : 200;
            String out = path.equals("/v1/messages") ? "{\"content\":[{\"type\":\"text\",\"text\":\"клод\"}],\"n\":1e3}"
                    : path.equals("/api/chat") ? "{\"message\":{\"content\":\"олама\"}}"
                    : "{\"choices\":[{\"message\":{\"content\":\"опен\"}}]}";
            byte[] bytes = out.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            x.sendResponseHeaders(code, bytes.length);
            x.getResponseBody().write(bytes);
            x.close();
        });
        server.start();
        Path cfgDir = Files.createTempDirectory("cfg");
        Config c = Config.load(cfgDir.resolve("livingmind.properties"));
        check(!c.aiOn() && c.answerEverything, "настройки по умолчанию");
        c.url = "http://127.0.0.1:" + server.getAddress().getPort();
        c.ai = "anthropic"; check(Llm.ask(c, "s", "привет").equals("клод"), "anthropic");
        c.ai = "ollama"; check(Llm.ask(c, "s", "привет").equals("олама"), "ollama, повтор без think");
        c.ai = "openai"; check(Llm.ask(c, "s", "привет").equals("опен"), "openai");
        c.save(cfgDir.resolve("livingmind.properties"));
        check(Config.load(cfgDir.resolve("livingmind.properties")).url.equals(c.url), "настройки сохраняются");
        server.stop(0);

        // Память версии 0.1 читается новой версией
        Mind old = Mind.fromJson("Искра", Files.readString(Path.of("tests/memory-v1.json")));
        check(old.seed == 42 && old.memory.fact("playerHome") != null && old.order == Goal.BUILD_HOUSE, "обновление без потери памяти");

        // Железный век с пустыми руками
        Percept iron = calm();
        simulate(new Mind("Ж", 1).plan(Goal.IRON_AGE, iron), iron.inv, false);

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
        check(!MindStore.search(dir, back, "замки", 3).isEmpty(), "поиск по всей истории");

        // Дом: от пустых карманов до всех материалов
        Mind h = new Mind("Д", 5);
        Percept q = calm();
        h.think(q);
        h.hear("Игрок", "построй дом 7 на 6", q);
        Map<String, Integer> end = simulate(h.plan(Goal.BUILD_HOUSE, q), q.inv, false);
        check(end.getOrDefault("planks", 0) + end.getOrDefault("cobble", 0) >= h.blueprint().blocks() - 8 && end.get("door") >= 1, "материалы на дом: " + end);

        navigation();
        combat();
        orders();

        System.out.println("OK, проверок пройдено: " + passed);
    }
}

/** Маленький блочный мир. Проходит найденный путь по шагам и проверяет, что каждый шаг физически возможен. */
class WorldSim implements PathFinder.World {
    final Map<Pos, Cell> blocks = new HashMap<>();
    int ground = 0;       // всё ниже — земля
    Cell groundKind = Cell.SOLID;

    public Cell cell(int x, int y, int z) {
        return blocks.getOrDefault(new Pos(x, y, z), y < ground ? groundKind : Cell.AIR);
    }

    public double digTicks(int x, int y, int z) { return 15; }

    void fill(int x0, int y0, int z0, int x1, int y1, int z1, Cell c) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) blocks.put(new Pos(x, y, z), c);
    }

    private Cell at(Pos p) { return cell(p.x(), p.y(), p.z()); }
    private boolean passable(Pos p) { Cell c = at(p); return c == Cell.AIR || c == Cell.LADDER || c == Cell.WATER; }

    static final class Run { Pos end; int dug, placed; String error; boolean complete; }

    Run walk(Pos start, Pos goal, int reach, int inventory) {
        Run run = new Run();
        Result r = PathFinder.find(this, start, goal, reach, inventory, 20000);
        run.complete = r.complete();
        Pos here = start;
        for (Step s : r.steps()) {
            for (Pos d : s.dig()) {
                if (at(d) == Cell.AIR) continue; // уже сломан раньше по пути
                if (at(d) != Cell.SOLID) { run.error = "копает не природный блок " + d; return run; }
                blocks.put(d, Cell.AIR);
                run.dug++;
            }
            if (s.place() != null) {
                if (!passable(s.place())) { run.error = "ставит в занятую клетку"; return run; }
                if (++run.placed > inventory) { run.error = "блоков не хватило"; return run; }
                blocks.put(s.place(), Cell.SOLID);
            }
            Pos to = s.to();
            if (!passable(to) || !passable(to.add(0, 1, 0))) { run.error = "входит в блок: " + s; return run; }
            Cell under = at(to.add(0, -1, 0));
            boolean supported = under == Cell.SOLID || under == Cell.PROTECTED || at(to) == Cell.WATER || at(to) == Cell.LADDER
                    || s.move() == Move.CLIMB;
            if (!supported) { run.error = "повис в воздухе: " + s; return run; }
            if (to.y() - here.y() > 1) { run.error = "прыжок выше блока"; return run; }
            if (here.y() - to.y() > 3) { run.error = "опасное падение"; return run; }
            here = to;
        }
        run.end = here;
        return run;
    }
}
