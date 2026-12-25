package ru.livingmind.brain;

import java.util.Locale;
import java.util.Random;
import java.util.regex.*;

/** Что именно строить: размеры, форма крыши, окна, материал. */
public record BuildSpec(int width, int depth, int height, Roof roof, boolean bigWindows, boolean tower,
                        String material, long seed) {
    public enum Roof { FLAT, GABLE, PYRAMID }

    private static final Pattern SIZE = Pattern.compile("(\\d{1,2})\\s*(?:на|x|х|×)\\s*(\\d{1,2})(?:\\s*(?:на|x|х|×)\\s*(\\d{1,2}))?");

    private static boolean has(String t, String... keys) {
        for (String k : keys) if (t.contains(k)) return true;
        return false;
    }

    private static int limit(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Всё, что не сказано, выбирается случайно — поэтому дома получаются разными. */
    public static BuildSpec fromWishes(String wishes, long seed) {
        String t = wishes.toLowerCase(Locale.ROOT).replace('ё', 'е');
        Random r = new Random(seed);
        boolean tower = has(t, "башн", "tower");
        int w = 5 + r.nextInt(4), d = 5 + r.nextInt(3), h = 3 + r.nextInt(2);
        if (has(t, "огромн", "гигант", "замок")) { w = 15; d = 11; h = 5; }
        else if (has(t, "больш", "просторн", "big", "large") && !has(t, "большими окн", "большие окн")) {
            w = 11 + r.nextInt(3); d = 9; h = 4;
        } else if (has(t, "маленьк", "небольш", "крошечн", "small")) { w = 5; d = 5; h = 3; }
        if (has(t, "квадрат")) d = w;
        if (tower) { w = 5; d = 5; h = 8; }
        if (has(t, "высок", "двухэтаж", "2 этаж")) h = Math.max(h, 6);
        Matcher m = SIZE.matcher(t);
        if (m.find()) {
            w = limit(Integer.parseInt(m.group(1)), 4, 17);
            d = limit(Integer.parseInt(m.group(2)), 4, 17);
            if (m.group(3) != null) h = limit(Integer.parseInt(m.group(3)), 3, 8);
        }
        Roof roof = Roof.values()[r.nextInt(3)];
        if (has(t, "плоск")) roof = Roof.FLAT;
        else if (has(t, "двускат", "остр", "треуголь")) roof = Roof.GABLE;
        else if (has(t, "пирамид", "шатр", "четырехскат")) roof = Roof.PYRAMID;
        if (tower && !has(t, "крыш")) roof = Roof.FLAT;
        boolean big = has(t, "больш окн", "большими окн", "большие окн", "панорам", "много окон") || r.nextInt(4) == 0;
        String material = has(t, "из камн", "каменн", "булыжник") ? "stone"
                : has(t, "из дерев", "деревянн", "из досок") ? "wood"
                : has(t, "кирпич") ? "brick" : has(t, "песчаник") ? "sandstone" : "";
        return new BuildSpec(w, d, h, roof, big, tower, material, seed);
    }

    public String encode() {
        return width + "," + depth + "," + height + "," + roof + "," + bigWindows + "," + tower + "," + material + "," + seed;
    }

    public static BuildSpec decode(String s) {
        String[] a = s.split(",", -1);
        return new BuildSpec(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]), Roof.valueOf(a[3]),
                Boolean.parseBoolean(a[4]), Boolean.parseBoolean(a[5]), a[6], Long.parseLong(a[7]));
    }

    public String describe() {
        return (tower ? "башня " : "дом ") + width + "×" + depth + ", высота стен " + height + ", крыша "
                + (roof == Roof.FLAT ? "плоская" : roof == Roof.GABLE ? "двускатная" : "пирамидой")
                + (bigWindows ? ", большие окна" : "")
                + (material.isEmpty() ? "" : ", материал: " + switch (material) {
                    case "stone" -> "камень"; case "wood" -> "дерево"; case "brick" -> "кирпич"; default -> "песчаник"; });
    }
}
