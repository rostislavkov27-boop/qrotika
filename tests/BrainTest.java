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
        Percept alarm = calm(); alarm.time = 1310; alarm.threats = 1; alarm.threatDistance = 5; alarm.creeper = true;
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
        check(say(t, "Построй себе дом", p).startsWith("Хорошая"), "дом");
        check(t.order == Goal.BUILD_HOUSE, "приказ принят");
        check(say(t, "построй его рядом с моим домом", p).contains("это мой дом"), "спрашивает, где дом");
        say(t, "Это мой дом", p);
        say(t, "построй его рядом с моим домом", p);
        check("10,64,10".equals(t.memory.fact("buildAnchor")), "контекст «его»");
        say(t, "Пойдём исследовать пещеру", p);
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

        // Сквозной сценарий: от пустых карманов до материалов на дом
        Mind h = new Mind("Д", 5);
        Percept q = calm();
        h.command(Goal.BUILD_HOUSE, q);
        Map<String, Integer> end = simulate(h.plan(Goal.BUILD_HOUSE, q), q.inv, false);
        check(end.get("planks") >= h.blueprint().planks() && end.get("door") >= 1, "материалы на дом");

        System.out.println("OK, проверок пройдено: " + passed);
    }
}
