package ru.livingmind.brain;

import java.util.*;

/** Фасад мозга: восприятие на входе, решение и слова на выходе. */
public final class Mind {
    public final String name;
    public final long seed;
    public final Personality personality;
    public final Memory memory = new Memory();
    public final Experience experience = new Experience();
    public final Needs needs = new Needs();
    public final Relationship relationship = new Relationship();

    public Goal current = Goal.IDLE;
    public String reason = "только что появился";
    public Goal order;
    public boolean autonomy = true;
    private final Deque<Job> jobs = new ArrayDeque<>();
    private final List<String> messages = new ArrayList<>();
    public String giveWhat = "food";
    public Chat.Intent gesture; // тело выполнит и обнулит
    public String equip;        // предмет, который тело должно взять в руку
    /** Поиск по всей истории; подключается телом. */
    public java.util.function.Function<String, List<String>> history = query -> List.of();
    private final Phrases phrases = new Phrases();
    private int orderTarget;
    private long orderUntil, born = -1, since;
    private String lastTopic = "";
    private List<DecisionEngine.Option> lastRanking = List.of();

    public Mind(String name, long seed) {
        this.name = name;
        this.seed = seed;
        this.personality = new Personality(seed);
    }

    public Goal think(Percept p) {
        if (born < 0) {
            born = p.time;
            memory.remember(p.time, "birth", "Я появился в этом мире", 10);
        }
        needs.update(p, current);
        runJobs(p);
        finishOrder(p);
        lastRanking = DecisionEngine.rank(this, p);
        DecisionEngine.Option top = commit(lastRanking, p);
        if (top.goal() != current) since = p.time;
        if (top.goal() != current)
            memory.remember(p.time, "goal", "Решил: " + top.goal().title + " — " + top.reason(), order == top.goal() ? 4 : 2);
        current = top.goal();
        reason = top.reason();
        return current;
    }

    /**
     * Начатое занятие не бросается ради чуть более привлекательного: держимся за него 15 секунд,
     * если только новое не срочное (опасность, голод, поручение) или не намного важнее.
     */
    private DecisionEngine.Option commit(List<DecisionEngine.Option> ranking, Percept p) {
        DecisionEngine.Option top = ranking.get(0);
        Goal t = top.goal();
        if (t == current || t == Goal.FLEE || t == Goal.FIGHT || t == Goal.EAT || t == order) return top;
        long hold = current == Goal.IDLE ? 100 : 300;
        if (p.time - since >= hold) return top;
        for (DecisionEngine.Option o : ranking)
            if (o.goal() == current && current != Goal.FLEE && current != Goal.FIGHT && top.score() < o.score() + 20) return o;
        return top;
    }

    /** Содержимое вкладок «Информация» и «Память». Строки с "# " — заголовки. */
    public record Panel(List<String> info, List<String> memory) {}

    public Panel panel(Percept p) {
        List<String> i = new ArrayList<>();
        i.add("# Сейчас");
        i.add(current.title);
        i.add("Почему: " + reason);
        i.add("Поручение: " + (order == null ? "нет" : order.title));
        i.add("Режим: " + (order == Goal.FOLLOW ? "идёт за вами" : order == Goal.STAY ? "ждёт на месте"
                : order == Goal.GUARD ? "охраняет вас" : autonomy ? "самостоятельный" : "только по просьбе"));
        List<Planner.Step> steps = plan(current, p);
        if (!steps.isEmpty()) {
            i.add("# Следующие шаги");
            for (Planner.Step s : steps.subList(0, Math.min(5, steps.size()))) i.add("- " + s.describe());
        }
        i.add("# Потребности");
        i.add("Еда: " + level((20 - p.hunger) * 5));
        i.add("Безопасность: " + (p.threats > 0 ? "высокая, рядом враги" : p.night && !p.atHome ? "средняя, ночь вне дома" : "спокойно"));
        i.add("Исследование: " + level(needs.explore));
        i.add("Общение: " + level(needs.social));
        i.add("Уют: " + level(needs.comfort));
        i.add("# Планы");
        i.addAll(projects(p));
        i.add("# Личность");
        i.add(personality.describe());
        i.add(relationship.describe());

        List<String> m = new ArrayList<>();
        m.add("# Что я знаю о вас");
        memory.facts().forEach((k, v) -> { if (k.startsWith("игрок ")) m.add(k.substring(6) + ": " + v); });
        m.add("# Места");
        memory.facts().forEach((k, v) -> {
            if (k.startsWith("место ")) m.add(k.substring(6) + ": " + v);
            else if (k.equals("home")) m.add("мой дом: " + v);
            else if (k.equals("playerHome")) m.add("ваш дом: " + v);
            else if (k.equals("farm")) m.add("ферма: " + v);
        });
        m.add("# Последние события");
        for (Memory.Episode e : memory.recent(40, 3)) m.add("День " + e.day() + ". " + e.text());
        return new Panel(i, m);
    }

    private static String level(double value) {
        return value > 66 ? "сильная" : value > 33 ? "заметная" : "спокойная";
    }

    // ---------- Поручения из нескольких шагов ----------

    /** Реплики, которые мозг хочет произнести сам (отчёты о шагах). */
    public List<String> drainMessages() {
        List<String> out = new ArrayList<>(messages);
        messages.clear();
        return out;
    }

    public Job job() { return jobs.peek(); }

    public String startJobs(List<Job> list, Percept p) {
        jobs.clear();
        jobs.addAll(list);
        StringBuilder sb = new StringBuilder(list.size() > 1 ? "Мой план:" : "Понял:");
        int i = 1;
        for (Job j : list) {
            sb.append(list.size() > 1 ? " " + i++ + ") " : " ");
            if (j.kind == Job.Kind.BUILD) sb.append(planBuild(j.target, p));
            else sb.append(j.describe());
            sb.append(list.size() > 1 ? ";" : ".");
        }
        relationship.record("order", 0.5);
        activate(p);
        return sb.toString();
    }

    /** Выбирает проект и честно считает материалы. */
    private String planBuild(String wishes, Percept p) {
        String home = memory.fact("home");
        if (home != null) {
            memory.learn("прежний дом", home);
            memory.forget("home");
        }
        memory.forget("site");
        memory.forget("buildAnchor");
        if (wishes.contains("моим домом") || wishes.contains("моего дома") || wishes.contains("рядом со мной")) {
            String mine = wishes.contains("рядом со мной") ? p.playerPosition : memory.fact("playerHome");
            if (mine != null) memory.learn("buildAnchor", mine);
        }
        BuildSpec spec = BuildSpec.fromWishes(wishes, seed * 31 + p.time);
        memory.learn("build.spec", spec.encode());
        int need = blueprint().blocks(), have = p.count("block");
        return "построить: " + spec.describe() + ". Нужно около " + need + " блоков, у меня " + have
                + (have >= need ? "" : ", остальное добуду");
    }

    private void activate(Percept p) {
        Job j = jobs.peek();
        if (j == null) { order = null; return; }
        order = j.goal();
        experience.pause(order.name(), 0);
        if (j.base < 0) j.base = p.count(j.target);
        if (j.kind == Job.Kind.EXPLORE || j.kind == Job.Kind.FARM) orderUntil = p.time + 3600;
        if (j.kind == Job.Kind.WOOD || j.kind == Job.Kind.STONE) orderTarget = j.base + j.count;
        if (j.kind == Job.Kind.GIVE) giveWhat = j.target;
    }

    private boolean jobDone(Job j, Percept p) {
        return switch (j.kind) {
            case EQUIP -> p.count(j.target) > 0 || j.target.equals("stone_sword") && p.count("iron_sword") > 0
                    || j.target.equals("stone_pickaxe") && p.count("iron_pickaxe") > 0;
            case WOOD, STONE -> p.count(j.target) >= j.base + j.count;
            case IRON -> p.count("iron_pickaxe") > 0 && p.count("iron_sword") > 0;
            case HUNT -> j.done >= j.count;
            case COOK -> p.count("raw_meat") == 0;
            case BUILD -> memory.fact("home") != null;
            case EXPLORE, FARM -> p.time > orderUntil;
            default -> false;
        };
    }

    private void runJobs(Percept p) {
        Job j = jobs.peek();
        if (j == null) return;
        if (order != j.goal()) activate(p);
        if (jobDone(j, p)) finishJob(p, true, "");
    }

    /** Тело сообщает о завершении шага (например, отдал вещи). */
    public void finishJob(Percept p, boolean ok, String why) {
        Job j = jobs.poll();
        if (j == null) return;
        if (ok && j.kind == Job.Kind.EQUIP) equip = j.target;
        String what = j.kind == Job.Kind.BUILD ? "постройка" : j.describe();
        memory.remember(p.time, ok ? "done" : "mistake", (ok ? "Выполнил: " : "Не смог: ") + what + (ok ? "" : " — " + why), 6);
        if (ok) relationship.record("done", 2);
        order = null;
        Job next = jobs.peek();
        String then = next == null ? "" : " Теперь: " + next.describe() + ".";
        messages.add(ok ? "Готово: " + what + "." + then : "Не получилось " + what + ": " + why + "." + then);
        activate(p);
    }

    public void killed(String species) {
        Job j = jobs.peek();
        if (j != null && j.kind == Job.Kind.HUNT && (j.target.isEmpty() || j.target.equals(species))) j.done++;
    }

    private void finishOrder(Percept p) {
        if (order == null || !jobs.isEmpty()) return;
        boolean done = (order == Goal.BUILD_HOUSE && memory.fact("home") != null)
                || (order == Goal.STOCK_WOOD && p.count("log") >= orderTarget)
                || (order == Goal.STOCK_STONE && p.count("cobble") >= orderTarget)
                || ((order == Goal.EXPLORE || order == Goal.FARM) && p.time > orderUntil)
                || (order == Goal.COOK && p.count("raw_meat") == 0)
                || (order == Goal.IRON_AGE && p.count("iron_pickaxe") > 0 && p.count("iron_sword") > 0);
        if (done) {
            memory.remember(p.time, "done", "Выполнил поручение: " + order.title, 6);
            relationship.record("done", 3);
            order = null;
        }
    }

    /** Первый шаг плана выполняется телом; после него план строится заново. */
    public List<Planner.Step> plan(Goal g, Percept p) {
        Map<String, Integer> want = new LinkedHashMap<>();
        switch (g) {
            case GET_TOOLS -> {
                if (p.count("stone_pickaxe") == 0) want.put("stone_pickaxe", 1);
                if (!p.armed()) want.put("stone_sword", 1);
            }
            case STOCK_WOOD -> {
                if (p.count("axe") == 0 && p.count("cobble") >= 3) want.put("axe", 1); // сначала топор, если есть из чего
                want.put("log", order == g ? orderTarget : 16);
            }
            case EQUIP -> { if (job() != null) want.put(job().target, 1); }
            case STOCK_STONE -> want.put("cobble", order == g ? orderTarget : 24);
            case BUILD_HOUSE -> {
                Blueprint b = blueprint();
                boolean started = p.buildBlocks >= 0;
                int blocks = started ? p.buildBlocks : b.blocks();
                int doors = started ? p.buildDoors : 1;
                int fences = started ? p.buildFences : (int) b.count(Blueprint.Role.WINDOW);
                int chests = started ? p.buildChests : 1;
                if (chests > 0 && p.count("chest") < chests) want.put("chest", chests);
                if (fences > p.count("glass") && fences > p.count("fence")) want.put("fence", fences);
                if (doors > 0) want.put("door", doors);
                int missing = blocks - p.count("block");
                if (missing > 0) {
                    // Чего нет из выданного, добываем сами: камень или доски по пожеланию
                    String kind = spec().material().equals("stone") ? "cobble" : "planks";
                    want.put(kind, p.count(kind) + missing);
                }
                if (p.count("axe") == 0 && p.count("cobble") >= 3) want.put("axe", 1);
            }
            case IRON_AGE -> {
                String next = null;
                if (p.count("iron_pickaxe") == 0) next = "iron_pickaxe";
                else if (p.count("iron_sword") == 0) next = "iron_sword";
                else for (String a : new String[]{"chestplate", "leggings", "helmet", "boots"})
                    if (next == null && !p.worn.contains(a)) next = "iron_" + a;
                if (next != null) want.put(next, p.count(next) + 1);
            }
            case COOK -> {
                if (p.count("raw_meat") > 0) want.put("cooked_meat", p.count("cooked_meat") + Math.min(8, p.count("raw_meat")));
            }
            case FARM -> {
                if (p.count("wheat") >= 3) want.put("bread", p.count("bread") + p.count("wheat") / 3);
                else if (p.count("hoe") == 0) want.put("hoe", 1);
            }
            default -> { }
        }
        return Planner.plan(want, p.inv, p.tableNearby, p.furnaceNearby);
    }

    public BuildSpec spec() {
        String s = memory.fact("build.spec");
        return s == null ? BuildSpec.fromWishes("", seed) : BuildSpec.decode(s);
    }

    public Blueprint blueprint() { return new Blueprint(spec()); }

    public void result(Goal g, boolean ok, String why, long time) {
        experience.record(g.name(), ok, why, time);
        if (ok) {
            personality.adjust("confidence", 0.002);
            if (g == Goal.EXPLORE) personality.adjust("curiosity", 0.003);
        } else {
            personality.adjust("confidence", -0.004);
            memory.remember(time, "mistake", "Не вышло (" + g.title + "): " + why, 5);
            Job j = jobs.peek();
            if (j != null && g == j.goal()) {
                // Поручение пробуем ещё, но не бесконечно; причину называем прямо
                experience.pause(g.name(), time + 100);
                if (++j.fails >= 3) {
                    Percept at = new Percept();
                    at.time = time;
                    finishJob(at, false, why);
                } else messages.add("Пока не выходит: " + why + ". Попробую иначе.");
            }
        }
    }

    public void hurt(long time, String source) {
        personality.adjust("caution", 0.004);
        memory.remember(time, "danger", "Получил урон: " + source, 4);
    }

    public void died(long time, String source) {
        personality.adjust("caution", 0.08);
        personality.adjust("confidence", -0.08);
        memory.remember(time, "death", "Я погиб (" + source + "). Нужно быть осторожнее", 10);
        order = null;
    }

    public void command(Goal g, Percept p) {
        jobs.clear();
        order = g;
        if (g != null) {
            relationship.record("order", 0.5);
            experience.record(g.name(), true, "", p.time); // новая просьба снимает паузу
            if (g == Goal.STOCK_WOOD) orderTarget = p.count("log") + 16;
            if (g == Goal.STOCK_STONE) orderTarget = p.count("cobble") + 24;
            if (g == Goal.EXPLORE) orderUntil = p.time + 3600;
            if (g == Goal.FARM) orderUntil = p.time + 4800;
        }
    }

    /** free = это болтовня, её лучше отдать языковой модели; text тогда запасной ответ. */
    public record Reply(String text, boolean free) {}

    public Reply hear(String player, String text, Percept p) {
        Chat.Parsed parsed = Chat.parse(text, lastTopic);
        memory.said(player, text);
        relationship.record("talk", 0.2);
        personality.adjust("friendliness", 0.001);
        needs.social = 0;
        // Дела (в том числе из нескольких шагов) разбираются раньше болтовни
        if (parsed.intent() != Chat.Intent.STOP && parsed.intent() != Chat.Intent.MY_HOME && parsed.intent() != Chat.Intent.NOTE) {
            List<Job> list = Orders.parse(text);
            if (!list.isEmpty()) {
                lastTopic = list.get(0).kind == Job.Kind.BUILD ? "house" : lastTopic;
                return new Reply(startJobs(list, p), false);
            }
        }
        return new Reply(answer(player, parsed, p), parsed.intent().smallTalk());
    }

    /** Вызывается, когда реплика действительно произнесена. */
    public void spoke(String text) { memory.said(name, text); }

    public String phrase(String key, String player, Percept p) {
        return phrases.pick(key, player, name, current.title, Math.round(p.health), p.hunger);
    }

    /** Действие по просьбе языковой модели: тот же путь и те же проверки, что у команд. */
    public String act(Chat.Intent intent, String player, Percept p) {
        return answer(player, new Chat.Parsed(intent, false, ""), p);
    }

    private String answer(String player, Chat.Parsed q, Percept p) {
        switch (q.intent()) {
            case STATUS -> {
                return "Сейчас я " + current.title + ": " + reason + ". Здоровье " + Math.round(p.health) + ", сытость " + p.hunger + ".";
            }
            case WHY -> { return "Потому что " + reason + "."; }
            case REMEMBER -> {
                StringBuilder sb = new StringBuilder("Помню вот что:");
                for (Memory.Episode e : memory.recent(4, 4)) sb.append(" [день ").append(e.day()).append("] ").append(e.text()).append('.');
                return sb.toString();
            }
            case RECALL -> {
                List<String> found = history.apply(q.arg());
                return found.isEmpty() ? "Про «" + q.arg() + "» ничего не помню." : "Вспоминаю: " + String.join(" | ", found);
            }
            case INVENTORY -> {
                StringBuilder sb = new StringBuilder("У меня:");
                p.inv.forEach((k, v) -> { if (v > 0 && !k.equals("food")) sb.append(' ').append(Words.item(k)).append(" ×").append(v).append(';'); });
                if (p.count("food") > 0) sb.append(" еды всего ×").append(p.count("food"));
                return sb.length() > 6 ? sb.toString() : "Пока пусто.";
            }
            case SEE -> { return p.sees.isEmpty() ? "Ничего особенного вокруг." : "Вижу: " + String.join(", ", p.sees) + "."; }
            case POSITION -> { return "Я на " + p.position + ", биом " + p.biome + "."; }
            case PLANS -> { return "Мои планы: " + String.join(", ", projects(p)) + "."; }
            case NOTE -> {
                String[] kv = q.arg().split("=", 2);
                String key = "игрок " + kv[0];
                String old = memory.fact(key);
                memory.learn(key, old == null || kv[0].equals("имя") ? kv[1] : old.contains(kv[1]) ? old : old + "; " + kv[1]);
                memory.remember(p.time, "note", player + ", " + kv[0] + ": " + kv[1], 7);
                return kv[0].equals("имя") ? "Приятно познакомиться, " + kv[1] + "! Запомнил." : "Запомнил.";
            }
            case MY_NAME -> {
                String n = memory.fact("игрок имя");
                return n == null ? "Ты " + player + ". Если зовут иначе, скажи «меня зовут ...»." : "Тебя зовут " + n + ".";
            }
            case ABOUT_ME -> {
                StringBuilder sb = new StringBuilder("Вот что я о тебе знаю:");
                memory.facts().forEach((k, v) -> { if (k.startsWith("игрок ")) sb.append(' ').append(k.substring(6)).append(": ").append(v).append('.'); });
                return sb.indexOf(".") < 0 ? "Пока мало. Расскажи, что ты любишь?" : sb.toString();
            }
            case WHERE -> { return where(q.arg()); }
            case FOLLOW -> { command(Goal.FOLLOW, p); return p.count("food") == 0 ? "Иду. Только еды у меня нет." : "Иду за тобой."; }
            case GUARD -> { command(Goal.GUARD, p); return p.armed() ? "Прикрою. Держись рядом." : "Прикрою, хотя меча у меня пока нет."; }
            case CAVE -> {
                command(Goal.FOLLOW, p);
                if (p.count("torch") < 4 || p.count("food") < 2)
                    return "Пойду за тобой, но учти: факелов " + p.count("torch") + ", еды " + p.count("food") + ".";
                return "Давай. Факелы и еда у меня есть.";
            }
            case COME -> { command(Goal.COME, p); return "Уже иду."; }
            case STAY -> { command(Goal.STAY, p); return "Подожду здесь. Если станет опасно, буду защищаться."; }
            case STOP -> { command(null, p); return "Хорошо, займусь своими делами."; }
            case EXPLORE -> {
                if (p.health < 10) return "Не сейчас: я ранен. Сначала восстановлюсь.";
                if (p.night && personality.get("caution") > 0.5 && relationship.trust() < 60)
                    return "Ночью одному слишком рискованно. Давай на рассвете или пойдём вместе.";
                command(Goal.EXPLORE, p);
                return "Пойду посмотрю, что вокруг.";
            }
            case BUILD -> {
                lastTopic = "house";
                if (memory.fact("home") != null) return "У меня уже есть дом: " + memory.fact("home") + ".";
                if (q.nearPlayerHome()) {
                    String home = memory.fact("playerHome");
                    if (home == null) return "Я не знаю, где твой дом. Встань в нём и скажи «это мой дом».";
                    memory.learn("buildAnchor", home);
                    memory.forget("site");
                }
                command(Goal.BUILD_HOUSE, p);
                return "Хорошая идея. Сначала соберу материалы.";
            }
            case WOOD -> { command(Goal.STOCK_WOOD, p); return "Схожу за деревом."; }
            case STONE -> { command(Goal.STOCK_STONE, p); return p.hasPickaxe() ? "Добуду камень." : "Сначала сделаю кирку, потом добуду камень."; }
            case IRON -> { command(Goal.IRON_AGE, p); return "Займусь железом. Руду придётся поискать."; }
            case COOK -> {
                if (p.count("raw_meat") == 0) return "Готовить нечего: сырого мяса нет.";
                command(Goal.COOK, p);
                return "Сейчас пожарю.";
            }
            case FARM -> {
                if (memory.fact("home") == null) return "Ферму разобью возле дома, а дома у меня ещё нет. Скажи «построй дом».";
                command(Goal.FARM, p);
                return "Займусь фермой. Нужна вода недалеко от дома.";
            }
            case GIVE -> {
                String t = q.arg();
                giveWhat = t.contains("дерев") || t.contains("бревн") ? "log" : t.contains("доск") ? "planks"
                        : t.contains("камен") || t.contains("камн") ? "cobble" : t.contains("желез") ? "iron_ingot"
                        : t.contains("факел") ? "torch" : t.contains("угол") || t.contains("угл") ? "coal"
                        : t.contains("хлеб") ? "bread" : "food";
                if (p.count(giveWhat) == 0) return "У меня этого нет: " + Words.item(giveWhat) + ".";
                command(Goal.GIVE, p);
                return "Конечно, сейчас отдам.";
            }
            case JUMP, CROUCH, DANCE -> { gesture = q.intent(); return q.intent() == Chat.Intent.DANCE ? "Смотри, как умею!" : "Вот так?"; }
            case MY_HOME -> {
                lastTopic = "house";
                memory.learn("playerHome", p.playerPosition);
                memory.remember(p.time, "fact", player + " показал свой дом: " + p.playerPosition, 7);
                return "Запомнил, где ты живёшь.";
            }
            case THANKS -> { relationship.record("thanks", 3); return "Всегда пожалуйста!"; }
            case SCOLD -> {
                relationship.record("conflict", -5);
                memory.remember(p.time, "conflict", player + " был недоволен мной", 6);
                return "Мне жаль, что так вышло. Скажи, что сделать иначе.";
            }
            case GREET -> { gesture = Chat.Intent.CROUCH; return phrase("greet", player, p); }
            case HOW_ARE_YOU -> { return phrase("howareyou", player, p); }
            case WHO -> { return phrase("who", player, p); }
            case YOU_LIKE -> { return phrase("youlike", player, p); }
            case WEATHER -> { return phrase(p.rain ? "weather_rain" : "weather_clear", player, p); }
            default -> { return phrase(q.intent().name().toLowerCase(Locale.ROOT), player, p); }
        }
    }

    private String where(String question) {
        for (String[] k : new String[][]{{"желез", "железо"}, {"уг", "уголь"}, {"алмаз", "алмазы"}, {"золот", "золото"},
                {"вод", "вода"}, {"лав", "лава"}, {"деревн", "деревня"}, {"жител", "деревня"}, {"спавнер", "спавнер"}}) {
            if (!question.contains(k[0])) continue;
            String at = memory.fact("место " + k[1]);
            if (k[1].equals("деревня") && at == null) at = memory.fact("village");
            return at == null ? "Пока не встречал: " + k[1] + ". Увижу, запомню." : k[1] + ": видел около " + at + ".";
        }
        return "Что именно искать? Я запоминаю железо, уголь, алмазы, золото, воду, лаву и деревни.";
    }

    /** Долгие проекты: что уже сделано и что впереди. */
    public List<String> projects(Percept p) {
        List<String> out = new ArrayList<>();
        out.add(mark(memory.fact("home") != null) + "свой дом");
        out.add(mark(p.count("stone_pickaxe") + p.count("iron_pickaxe") > 0 && p.armed()) + "инструменты и меч");
        out.add(mark(p.count("iron_pickaxe") > 0 && p.count("iron_sword") > 0) + "железное оружие");
        out.add(mark(p.worn.size() >= 4) + "полная броня");
        out.add(mark(memory.fact("farm") != null) + "ферма");
        out.add(mark(memory.fact("village") != null || memory.fact("место деревня") != null) + "найти деревню");
        return out;
    }

    private static String mark(boolean done) { return done ? "[готово] " : "[впереди] "; }

    public List<String> report(Percept p) {
        List<String> r = new ArrayList<>();
        r.add("== Личность ==");
        r.add(name + ", дней в мире: " + (born < 0 ? 0 : (p.time - born) / 24000));
        r.add(personality.describe());
        r.add("Отношения: " + relationship.describe());
        r.add("== Состояние ==");
        r.add("Здоровье " + Math.round(p.health) + "/" + Math.round(p.maxHealth) + ", сытость " + p.hunger + "/20");
        r.add("Позиция " + p.position + ", биом " + p.biome);
        r.add("Инвентарь: " + p.inv);
        r.add("== Мышление ==");
        r.add("Сейчас: " + current.title + " — " + reason);
        r.add("Поручение: " + (order == null ? "нет" : order.title));
        r.add("Опасность: врагов рядом " + p.threats);
        for (Planner.Step s : plan(current, p)) r.add(" план: " + s.describe());
        for (var o : lastRanking.subList(0, Math.min(4, lastRanking.size())))
            r.add(" вариант: " + o.goal().title + " (" + Math.round(o.score()) + ")");
        r.add("== Долгие проекты ==");
        r.addAll(projects(p));
        r.add("== Память: факты ==");
        memory.facts().forEach((k, v) -> r.add(k + " = " + v));
        r.add("== Память: опыт ==");
        r.addAll(experience.describe());
        r.add("== Журнал ==");
        for (Memory.Episode e : memory.recent(40, 1)) r.add("День " + e.day() + ": " + e.text());
        return r;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1);
        m.put("seed", seed);
        m.put("born", born);
        m.put("autonomy", autonomy);
        m.put("order", order == null ? "" : order.name());
        m.put("orderTarget", orderTarget);
        m.put("orderUntil", orderUntil);
        m.put("lastTopic", lastTopic);
        List<Object> queue = new ArrayList<>();
        for (Job j : jobs) queue.add(List.of(j.kind.name(), j.target, j.count, j.done, j.base));
        m.put("jobs", queue);
        m.put("personality", personality.save());
        m.put("memory", memory.save());
        m.put("experience", experience.save());
        m.put("relationship", relationship.save());
        return Json.write(m);
    }

    public static Mind fromJson(String name, String json) {
        Map<?, ?> m = (Map<?, ?>) Json.parse(json);
        Mind mind = new Mind(name, ((Number) m.get("seed")).longValue());
        mind.born = ((Number) m.get("born")).longValue();
        mind.autonomy = (Boolean) m.get("autonomy");
        String o = (String) m.get("order");
        mind.order = o.isEmpty() ? null : Goal.valueOf(o);
        mind.orderTarget = ((Number) m.get("orderTarget")).intValue();
        mind.orderUntil = ((Number) m.get("orderUntil")).longValue();
        mind.lastTopic = (String) m.get("lastTopic");
        if (m.get("jobs") instanceof List<?> queue)
            for (Object o2 : queue) {
                List<?> l = (List<?>) o2;
                Job j = new Job(Job.Kind.valueOf((String) l.get(0)), (String) l.get(1), ((Number) l.get(2)).intValue());
                j.done = ((Number) l.get(3)).intValue();
                j.base = ((Number) l.get(4)).intValue();
                mind.jobs.add(j);
            }
        mind.personality.load((Map<?, ?>) m.get("personality"));
        mind.memory.load((Map<?, ?>) m.get("memory"));
        mind.experience.load((Map<?, ?>) m.get("experience"));
        mind.relationship.load((Map<?, ?>) m.get("relationship"));
        return mind;
    }
}
