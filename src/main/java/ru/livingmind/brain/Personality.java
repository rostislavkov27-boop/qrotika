package ru.livingmind.brain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Черты характера 0..1: уникальны при рождении и медленно меняются от опыта. */
public final class Personality {
    public static final String[] TRAITS = {"curiosity", "caution", "independence", "friendliness", "confidence"};
    private static final String[] NAMES = {"любопытство", "осторожность", "самостоятельность", "дружелюбие", "уверенность"};
    private final Map<String, Double> values = new LinkedHashMap<>();

    public Personality(long seed) {
        Random r = new Random(seed);
        for (String t : TRAITS) values.put(t, 0.2 + r.nextDouble() * 0.6);
    }

    public double get(String trait) { return values.getOrDefault(trait, 0.5); }

    public void adjust(String trait, double delta) {
        values.put(trait, Math.max(0.05, Math.min(0.95, get(trait) + delta)));
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < TRAITS.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(NAMES[i]).append(' ').append(Math.round(get(TRAITS[i]) * 100)).append('%');
        }
        return sb.toString();
    }

    Map<String, Object> save() { return new LinkedHashMap<>(values); }

    void load(Map<?, ?> m) {
        for (String t : TRAITS) if (m.get(t) instanceof Number n) values.put(t, n.doubleValue());
    }
}
