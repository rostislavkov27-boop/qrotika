package ru.livingmind.brain;

import java.util.*;
import java.util.regex.*;

/** Превращает «возьми топор и наруби дерева» в последовательность шагов. */
public final class Orders {
    private static boolean has(String t, String... keys) {
        for (String k : keys) if (t.contains(k)) return true;
        return false;
    }

    private static int number(String t, int fallback) {
        Matcher m = Pattern.compile(" (\\d{1,3}) ").matcher(t);
        if (m.find()) return Math.max(1, Math.min(128, Integer.parseInt(m.group(1))));
        String[] words = {" одн", " два ", " две ", " двух ", " три ", " трех ", " четыр", " пять ", " пяти ", " десят"};
        int[] values = {1, 2, 2, 2, 3, 3, 4, 5, 5, 10};
        for (int i = 0; i < words.length; i++) if (t.contains(words[i])) return values[i];
        return fallback;
    }

    private static String animal(String t) {
        if (has(t, "овц", "овеч", "баран", "sheep")) return "sheep";
        if (has(t, "коров", "говяд", " бык", "cow")) return "cow";
        if (has(t, "свин", "порос", " pig")) return "pig";
        if (has(t, "куриц", "кур ", "курят", "chicken")) return "chicken";
        if (has(t, "кролик", "зайц", "rabbit")) return "rabbit";
        return "";
    }

    private static List<Job> one(String t) {
        List<Job> out = new ArrayList<>();
        String beast = animal(t);
        if (has(t, " не ", "почему", "зачем", "где ", "помнишь", "расскажи", "что ты ", "?")) return out;
        boolean kill = has(t, "убей", "убить", "заруби", "забей", "поохот", "охоть", "kill", "hunt");
        if (kill && !beast.isEmpty()) out.add(new Job(Job.Kind.HUNT, beast, number(t, 1)));
        else if (has(t, "добудь еду", "добудь еды", "добыть еду", "найди еду", "найди еды", "достань еду", "принеси еду",
                "принеси еды", "добудь мясо", "добудь мяса", "поохот", "добудь пищу", "get food")) {
            out.add(new Job(Job.Kind.HUNT, beast, number(t, 2)));
            out.add(new Job(Job.Kind.COOK, "", 1));
        } else if (has(t, "приготовь", "пожарь", "зажарь", " cook")) out.add(new Job(Job.Kind.COOK, "", 1));
        else if (has(t, "построй", "построить", "построим", " строй ", "возведи", " build "))
            out.add(new Job(Job.Kind.BUILD, t.trim(), 1));
        else if (has(t, "наруби", "сруби", "руби ", "дров", "добудь дерев", "добыть дерев", "принеси дерев", "набери дерев", "chop"))
            out.add(new Job(Job.Kind.WOOD, "log", number(t, 16)));
        else if (has(t, "добудь кам", "накопай кам", "наломай кам", "принеси кам", "набери кам", "добудь булыж", "накопай булыж"))
            out.add(new Job(Job.Kind.STONE, "cobble", number(t, 24)));
        else if (has(t, "желез") && has(t, "добудь", "найди", "накопай", "займись", "скуй", "сделай"))
            out.add(new Job(Job.Kind.IRON, "", 1));
        else if (has(t, "возьми", "достань", "экипируй", "сделай", "скрафти", "вооружись")) {
            String tool = has(t, "топор") ? "axe" : has(t, "кирк") ? "stone_pickaxe" : has(t, "меч", "вооружись") ? "stone_sword"
                    : has(t, "щит") ? "shield" : has(t, "лопат") ? "shovel" : "";
            if (!tool.isEmpty()) out.add(new Job(Job.Kind.EQUIP, tool, 1));
        }
        if (out.isEmpty()) {
            if (has(t, " дай ", " отдай ", "поделись"))
                out.add(new Job(Job.Kind.GIVE, has(t, "дерев", "бревн") ? "log" : has(t, "доск") ? "planks"
                        : has(t, "камн", "камен", "булыж") ? "cobble" : has(t, "желез") ? "iron_ingot"
                        : has(t, "факел") ? "torch" : has(t, "уголь", "угл") ? "coal" : "food", 1));
            else if (has(t, "за мной", "следуй")) out.add(new Job(Job.Kind.FOLLOW, "", 1));
            else if (has(t, "ко мне", "вернись", "подойди")) out.add(new Job(Job.Kind.COME, "", 1));
            else if (has(t, "охраняй", "защищай")) out.add(new Job(Job.Kind.GUARD, "", 1));
            else if (has(t, "жди здесь", "останься", " стой ")) out.add(new Job(Job.Kind.STAY, "", 1));
            else if (has(t, "разведай", "исследуй")) out.add(new Job(Job.Kind.EXPLORE, "", 1));
        }
        return out;
    }

    public static List<Job> parse(String raw) {
        String t = raw.toLowerCase(Locale.ROOT).replace('ё', 'е');
        t = " " + t.replaceAll("[^\\p{L}\\p{N}?×]+", " ").trim() + " ";
        // Пожелания к постройке могут содержать «и», поэтому режем только перед узнаваемыми действиями
        String[] pieces = t.split(" (?:и потом|а потом|потом|затем|после этого|и) ");
        List<String> merged = new ArrayList<>();
        for (String piece : pieces) {
            String p = " " + piece.trim() + " ";
            if (merged.isEmpty() || !one(p).isEmpty()) merged.add(p);
            else merged.set(merged.size() - 1, merged.get(merged.size() - 1) + "и " + piece.trim() + " ");
        }
        List<Job> out = new ArrayList<>();
        for (String p : merged) out.addAll(one(p));
        return out;
    }

    /** Шаги из ответа языковой модели: «WOOD 16; HUNT sheep 1; BUILD большой дом». */
    public static List<Job> fromPlan(String plan) {
        List<Job> out = new ArrayList<>();
        for (String item : plan.split(";")) {
            String[] w = item.trim().split("\\s+");
            Job.Kind kind;
            try { kind = Job.Kind.valueOf(w[0].toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { continue; }
            String arg = item.trim().substring(w[0].length()).trim().toLowerCase(Locale.ROOT);
            int count = number(" " + arg.replaceAll("[^\\p{L}\\p{N}]+", " ") + " ", 0);
            switch (kind) {
                case WOOD -> out.add(new Job(kind, "log", count == 0 ? 16 : count));
                case STONE -> out.add(new Job(kind, "cobble", count == 0 ? 24 : count));
                case HUNT -> out.add(new Job(kind, animal(" " + arg + " "), count == 0 ? 1 : count));
                case EQUIP -> {
                    String tool = arg.contains("axe") && !arg.contains("pick") || arg.contains("топор") ? "axe"
                            : arg.contains("pick") || arg.contains("кирк") ? "stone_pickaxe"
                            : arg.contains("shield") || arg.contains("щит") ? "shield" : "stone_sword";
                    out.add(new Job(kind, tool, 1));
                }
                case BUILD -> out.add(new Job(kind, arg, 1));
                case GIVE -> out.add(new Job(kind, Set.of("food", "log", "planks", "cobble", "iron_ingot", "torch", "coal").contains(arg) ? arg : "food", 1));
                default -> out.add(new Job(kind, "", 1));
            }
        }
        return out;
    }
}
