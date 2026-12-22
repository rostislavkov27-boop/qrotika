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
    private int orderTarget;
    private long orderUntil, born = -1;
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
        finishOrder(p);
        lastRanking = DecisionEngine.rank(this, p);
        DecisionEngine.Option top = lastRanking.get(0);
        if (top.goal() != current)
            memory.remember(p.time, "goal", "Решил: " + top.goal().title + " — " + top.reason(), order == top.goal() ? 4 : 2);
        current = top.goal();
        reason = top.reason();
        return current;
    }

    private void finishOrder(Percept p) {
        if (order == null) return;
        boolean done = (order == Goal.BUILD_HOUSE && memory.fact("home") != null)
                || (order == Goal.STOCK_WOOD && p.count("log") >= orderTarget)
                || (order == Goal.STOCK_STONE && p.count("cobble") >= orderTarget)
                || (order == Goal.EXPLORE && p.time > orderUntil);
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
            case STOCK_WOOD -> want.put("log", order == g ? orderTarget : 16);
            case STOCK_STONE -> want.put("cobble", order == g ? orderTarget : 24);
            case BUILD_HOUSE -> {
                Blueprint b = blueprint();
                boolean started = p.buildPlanks >= 0;
                int planks = started ? p.buildPlanks : b.planks();
                int doors = started ? p.buildDoors : 1;
                int fences = started ? p.buildFences : (int) b.count(Blueprint.Role.WINDOW);
                int chests = started ? p.buildChests : 1;
                if (chests > 0) want.put("chest", chests);
                if (fences > 0) want.put("fence", fences);
                if (doors > 0) want.put("door", doors);
                if (planks > 0) want.put("planks", planks);
            }
            default -> { }
        }
        return Planner.plan(want, p.inv, p.tableNearby);
    }

    public Blueprint blueprint() { return new Blueprint(seed); }

    public void result(Goal g, boolean ok, String why, long time) {
        experience.record(g.name(), ok, why, time);
        if (ok) {
            personality.adjust("confidence", 0.002);
            if (g == Goal.EXPLORE) personality.adjust("curiosity", 0.003);
        } else {
            personality.adjust("confidence", -0.004);
            memory.remember(time, "mistake", "Не вышло (" + g.title + "): " + why, 5);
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
        order = g;
        if (g != null) {
            relationship.record("order", 0.5);
            experience.record(g.name(), true, "", p.time); // новая просьба снимает паузу
            if (g == Goal.STOCK_WOOD) orderTarget = p.count("log") + 16;
            if (g == Goal.STOCK_STONE) orderTarget = p.count("cobble") + 24;
            if (g == Goal.EXPLORE) orderUntil = p.time + 3600;
        }
    }

    /** Возвращает ответ или null, если фраза непонятна и не адресована лично. */
    public String hear(String player, String text, boolean addressed, Percept p) {
        Chat.Parsed parsed = Chat.parse(text, lastTopic);
        if (parsed.intent == Chat.Intent.UNKNOWN && !addressed) return null;
        memory.said(player, text);
        relationship.record("talk", 0.2);
        personality.adjust("friendliness", 0.001);
        String reply = answer(player, parsed, p);
        memory.said(name, reply);
        return reply;
    }

    private String answer(String player, Chat.Parsed q, Percept p) {
        switch (q.intent) {
            case GREET -> {
                return relationship.trust() > 60 ? "Привет, " + player + "! Рад тебя видеть. Может, сходим куда-нибудь вместе?"
                        : "Привет, " + player + "! Сейчас я " + current.title + ".";
            }
            case STATUS -> {
                return "Сейчас я " + current.title + ": " + reason + ". Здоровье " + Math.round(p.health) + ", сытость " + p.hunger + ".";
            }
            case WHY -> { return "Потому что " + reason + "."; }
            case REMEMBER -> {
                StringBuilder sb = new StringBuilder("Помню вот что:");
                for (Memory.Episode e : memory.recent(3, 4)) sb.append(" [день ").append(e.day()).append("] ").append(e.text()).append('.');
                return sb.toString();
            }
            case INVENTORY -> {
                StringBuilder sb = new StringBuilder("У меня:");
                p.inv.forEach((k, v) -> { if (v > 0) sb.append(' ').append(Words.item(k)).append(" ×").append(v).append(';'); });
                return sb.length() > 6 ? sb.toString() : "Пока пусто.";
            }
            case FOLLOW -> { command(Goal.FOLLOW, p); return p.count("food") == 0 ? "Иду. Только еды у меня нет." : "Иду за тобой."; }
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
                if (q.nearPlayerHome) {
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
            default -> { return "Не совсем понял. Могу идти за тобой, ждать, строить дом, добывать дерево и камень, исследовать."; }
        }
    }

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
        mind.personality.load((Map<?, ?>) m.get("personality"));
        mind.memory.load((Map<?, ?>) m.get("memory"));
        mind.experience.load((Map<?, ?>) m.get("experience"));
        mind.relationship.load((Map<?, ?>) m.get("relationship"));
        return mind;
    }
}
