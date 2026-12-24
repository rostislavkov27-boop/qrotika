package ru.livingmind.brain;

import java.util.*;

/** Utility AI: каждое занятие получает оценку, побеждает самая высокая. */
final class DecisionEngine {
    record Option(Goal goal, double score, String reason) {}

    static List<Option> rank(Mind m, Percept p) {
        List<Option> o = new ArrayList<>();
        Personality c = m.personality;
        double caution = c.get("caution");
        boolean hasHome = m.memory.fact("home") != null;

        // Выживание: не зависит ни от приказов, ни от настроек самостоятельности
        if (p.threats > 0 && p.threatDistance < 14) {
            boolean run = p.health < 6 + caution * 6 || p.creeper || p.threats > (p.armed() ? 3 : 1)
                    || m.current == Goal.FLEE; // начал отходить — отходит, пока не оторвётся
            if (run) o.add(new Option(Goal.FLEE, 100, "враг слишком опасен для моего состояния"));
            else if (p.threatDistance < 9 || (m.current == Goal.FIGHT && p.threatDistance < 12))
                o.add(new Option(Goal.FIGHT, 90, "враг рядом, и я справлюсь"));
            // далёкого слабого врага он просто держит в поле зрения, а не мечется
        }
        if (p.count("food") > 0 && (p.hunger <= 14 || (p.health < p.maxHealth && p.hunger < 18)))
            o.add(new Option(Goal.EAT, 85, "пора подкрепиться"));

        add(o, m, p, Goal.FIND_FOOD, p.count("food") < 2 && p.hunger < 16 ? 40 + (16 - p.hunger) * 3 : 0, "еда заканчивается");

        if (m.order != null) {
            boolean blocked = m.experience.blocked(m.order.name(), p.time);
            if (!blocked) o.add(new Option(m.order, 70 + m.relationship.trust() / 20.0, "ты меня об этом попросил"));
        }
        if (m.autonomy) {
            double ind = c.get("independence");
            if (hasHome) {
                add(o, m, p, Goal.RETURN_HOME, p.night && !p.atHome ? 50 + caution * 30 : p.night ? 0 : m.needs.comfort * 0.2, "дома безопаснее");
                add(o, m, p, Goal.REST, p.night && p.atHome ? 48 + caution * 25 : 0, "ночь лучше переждать дома");
                add(o, m, p, Goal.STORE_ITEMS, m.memory.fact("chest") != null && (p.count("cobble") > 40 || p.count("log") > 24) ? 40 : 0, "в инвентаре накопилось лишнее");
            } else {
                add(o, m, p, Goal.BUILD_HOUSE, 32 + ind * 16 + (p.night ? 6 : 0), "мне нужно своё безопасное жильё");
            }
            boolean needTools = p.count("stone_pickaxe") == 0 || !p.armed();
            add(o, m, p, Goal.GET_TOOLS, needTools ? 46 + caution * 8 : 0, "без инструментов и оружия трудно выжить");
            add(o, m, p, Goal.STOCK_WOOD, p.count("log") < 12 ? 24 + ind * 8 : 0, "запас дерева мал");
            add(o, m, p, Goal.STOCK_STONE, p.count("cobble") < 24 && p.hasPickaxe() ? 20 + ind * 8 : 0, "камень пригодится для проектов");
            if (hasHome) {
                boolean needIron = p.count("iron_pickaxe") == 0 || p.count("iron_sword") == 0 || p.worn.size() < 4;
                add(o, m, p, Goal.IRON_AGE, needIron && !needTools ? 30 + ind * 12 : 0, "железное снаряжение надёжнее");
                add(o, m, p, Goal.COOK, p.count("raw_meat") > 0 ? 44 : 0, "жареное мясо сытнее сырого");
                add(o, m, p, Goal.FARM, p.night ? 0 : p.farmRipe > 0 ? 45 : p.count("food") < 6 || p.count("wheat") >= 3 ? 34 : 18, "своя ферма даст запас еды");
            }
            add(o, m, p, Goal.EXPLORE, (c.get("curiosity") * 25 + m.needs.explore * 0.3) * (p.night ? 1 - caution : 1), "хочется узнать, что вокруг");
            add(o, m, p, Goal.VISIT_PLAYER, p.playerNear ? 0 : c.get("friendliness") * m.needs.social * 0.4, "давно не виделись");
        }
        o.add(new Option(Goal.IDLE, 5, "срочных дел нет"));
        o.sort(Comparator.comparingDouble(Option::score).reversed());
        return o;
    }

    private static void add(List<Option> o, Mind m, Percept p, Goal g, double base, String reason) {
        if (base <= 0 || m.experience.blocked(g.name(), p.time)) return;
        double score = base * m.experience.weight(g.name());
        if (m.current == g) score += 8; // гистерезис: не метаться между занятиями
        o.add(new Option(g, score, reason));
    }
}
