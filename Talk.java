package ru.livingmind.brain;

import java.util.*;
import java.util.regex.*;

/** Что сообщается языковой модели и как разбирается её ответ. */
public final class Talk {
    /** Модель может только попросить действие из этого списка; выполнение проверяет сам компаньон. */
    private static final Set<Chat.Intent> ALLOWED = EnumSet.range(Chat.Intent.FOLLOW, Chat.Intent.DANCE);
    private static final Pattern ACTION = Pattern.compile("\\[\\s*ACTION\\s*:\\s*([A-Z_]+)\\s*]", Pattern.CASE_INSENSITIVE);

    public record Answer(String text, Chat.Intent action, List<Job> jobs) {}

    public static String system(Mind m, Percept p, String player, List<String> recalled) {
        StringBuilder s = new StringBuilder();
        s.append("Ты ").append(m.name).append(", живой компаньон игрока ").append(player)
         .append(" внутри мира Minecraft. Ты отдельная личность со своими желаниями. ")
         .append("Отвечай на языке игрока, по-дружески, 1-3 коротких предложения, без разметки и эмодзи. ")
         .append("Можно отвечать на любые темы и задавать встречные вопросы. ")
         .append("Не выдумывай события в игре: опирайся только на данные ниже.\n");
        s.append("Характер: ").append(m.personality.describe()).append(". Отношения: ").append(m.relationship.describe()).append(".\n");
        s.append("Сейчас: ").append(m.current.title).append(" (").append(m.reason).append("). Здоровье ")
         .append(Math.round(p.health)).append(", сытость ").append(p.hunger).append(", ")
         .append(p.night ? "ночь" : "день").append(p.rain ? ", дождь" : "").append(", биом ").append(p.biome).append(".\n");
        s.append("Инвентарь: ").append(p.inv).append(". Вокруг: ").append(p.sees).append(".\n");
        s.append("Факты, которые ты знаешь: ").append(m.memory.facts()).append(".\n");
        s.append("Недавние события:");
        for (Memory.Episode e : m.memory.recent(8, 4)) s.append(" день ").append(e.day()).append(": ").append(e.text()).append(';');
        if (!recalled.isEmpty()) s.append("\nИз давней памяти по теме: ").append(String.join(" | ", recalled));
        List<String> talk = m.memory.talk();
        s.append("\nНедавний разговор:\n").append(String.join("\n", talk.subList(Math.max(0, talk.size() - 16), talk.size())));
        s.append("\nЕсли игрок просит тебя что-то СДЕЛАТЬ, добавь в конце ответа одну метку [ACTION:X], где X из списка ")
         .append(ALLOWED).append(". Без явной просьбы метку не добавляй.");
        s.append("\nЕсли просьба состоит из игровых дел, вместо ACTION добавь одну метку [PLAN: шаг; шаг]. Шаги: ")
         .append("EQUIP axe|pickaxe|sword|shield; WOOD число; STONE число; IRON; HUNT sheep|cow|pig|chicken|rabbit число; ")
         .append("COOK; BUILD описание по-русски; GIVE food|log|cobble; FARM; FOLLOW; COME; STAY; GUARD; EXPLORE. ")
         .append("Не обещай того, чего нет в этом списке.");
        return s.toString();
    }

    public static Answer split(String raw) {
        String text = raw.replaceAll("(?s)<think>.*?</think>", "");
        Chat.Intent action = null;
        Matcher m = ACTION.matcher(text);
        if (m.find()) {
            for (Chat.Intent i : ALLOWED)
                if (i.name().equalsIgnoreCase(m.group(1)) && i != Chat.Intent.MY_HOME && i != Chat.Intent.GIVE) action = i;
        }
        text = ACTION.matcher(text).replaceAll("");
        List<Job> jobs = new ArrayList<>();
        Matcher plan = Pattern.compile("\\[\\s*PLAN\\s*:([^\\]]*)]", Pattern.CASE_INSENSITIVE).matcher(text);
        if (plan.find()) jobs = Orders.fromPlan(plan.group(1));
        text = plan.replaceAll("");
        // Чат Minecraft однострочный и не умеет рисовать эмодзи
        text = text.replaceAll("[\\x{10000}-\\x{10FFFF}]", "").replaceAll("\\s+", " ").replace("**", "").trim();
        if (text.length() > 500) text = text.substring(0, 500) + "…";
        return new Answer(text, action, jobs);
    }
}
