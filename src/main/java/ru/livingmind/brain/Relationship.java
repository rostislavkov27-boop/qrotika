package ru.livingmind.brain;

import java.util.*;

public final class Relationship {
    private final Map<String, Double> facts = new LinkedHashMap<>();

    public void record(String key, double value) {
        facts.merge(key, value, Double::sum);
    }

    public double trust() {
        double t = facts.getOrDefault("done", 0.0) + facts.getOrDefault("gift", 0.0) + facts.getOrDefault("thanks", 0.0)
                + facts.getOrDefault("talk", 0.0);
        t += facts.getOrDefault("order", 0.0);
        t -= facts.getOrDefault("conflict", 0.0);
        return Math.max(0, Math.min(100, t * 10));
    }

    public String describe() {
        double t = trust();
        if (t > 70) return "очень доверяю (" + Math.round(t) + ")";
        if (t > 40) return "доверие (" + Math.round(t) + ")";
        if (t > 10) return "neutral (" + Math.round(t) + ")";
        return "напряжённо (" + Math.round(t) + ")";
    }

    Map<String, Object> save() { return new LinkedHashMap<>(facts); }

    void load(Map<?, ?> m) {
        facts.clear();
        m.forEach((k, v) -> { if (v instanceof Number n) facts.put((String) k, n.doubleValue()); });
    }
}
