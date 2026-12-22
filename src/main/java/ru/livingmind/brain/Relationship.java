package ru.livingmind.brain;

import java.util.LinkedHashMap;
import java.util.Map;

/** История отношений с одним игроком: не только число, но и что именно происходило. */
public final class Relationship {
    private double trust = 30;
    private final Map<String, Integer> history = new LinkedHashMap<>();

    public double trust() { return trust; }
    public int times(String event) { return history.getOrDefault(event, 0); }

    public void record(String event, double delta) {
        history.merge(event, 1, Integer::sum);
        trust = Math.max(0, Math.min(100, trust + delta));
    }

    public String describe() {
        return "доверие " + Math.round(trust) + "/100; разговоров " + times("talk") + ", поручений " + times("order")
                + ", благодарностей " + times("thanks") + ", ссор " + times("conflict");
    }

    Map<String, Object> save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("trust", trust);
        m.put("history", new LinkedHashMap<>(history));
        return m;
    }

    void load(Map<?, ?> m) {
        trust = ((Number) m.get("trust")).doubleValue();
        history.clear();
        ((Map<?, ?>) m.get("history")).forEach((k, v) -> history.put((String) k, ((Number) v).intValue()));
    }
}
