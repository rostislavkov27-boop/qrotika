package ru.livingmind.brain;

import java.util.*;

/** Эпизоды (что произошло), факты (что я знаю) и недавний разговор. */
public final class Memory {
    public record Episode(long day, String type, String text, int importance) {}

    static final int MAX_EPISODES = 3000;
    final List<String> pending = new ArrayList<>(); // ждёт дозаписи в вечную историю
    private final List<Episode> episodes = new ArrayList<>();
    private final Map<String, String> facts = new LinkedHashMap<>();
    private final List<String> talk = new ArrayList<>();

    public void remember(long time, String type, String text, int importance) {
        episodes.add(new Episode(time / 24000, type, text, importance));
        pending.add("день " + time / 24000 + ": " + text.replace('\n', ' '));
        if (episodes.size() > MAX_EPISODES) {
            // Забываем самое неважное, начиная с самого старого; важное остаётся.
            int victim = 0;
            for (int i = 1; i < episodes.size() - 1; i++)
                if (episodes.get(i).importance() < episodes.get(victim).importance()) victim = i;
            episodes.remove(victim);
        }
    }

    public List<Episode> recent(int n, int minImportance) {
        List<Episode> out = new ArrayList<>();
        for (int i = episodes.size() - 1; i >= 0 && out.size() < n; i--)
            if (episodes.get(i).importance() >= minImportance) out.add(episodes.get(i));
        return out;
    }

    public int size() { return episodes.size(); }
    public String fact(String key) { return facts.get(key); }
    public void learn(String key, String value) { facts.put(key, value); }
    public void forget(String key) { facts.remove(key); }
    public Map<String, String> facts() { return Collections.unmodifiableMap(facts); }

    public void said(String who, String text) {
        talk.add(who + ": " + text);
        pending.add(who + ": " + text.replace('\n', ' '));
        while (talk.size() > 40) talk.remove(0);
    }

    public List<String> talk() { return Collections.unmodifiableList(talk); }

    Map<String, Object> save() {
        List<Object> list = new ArrayList<>();
        for (Episode e : episodes) list.add(List.of(e.day(), e.type(), e.text(), e.importance()));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("episodes", list);
        m.put("facts", new LinkedHashMap<>(facts));
        m.put("talk", new ArrayList<>(talk));
        return m;
    }

    void load(Map<?, ?> m) {
        episodes.clear(); facts.clear(); talk.clear();
        if (m.get("episodes") instanceof List<?> l)
            for (Object o : l) {
                List<?> e = (List<?>) o;
                episodes.add(new Episode(((Number) e.get(0)).longValue(), (String) e.get(1), (String) e.get(2), ((Number) e.get(3)).intValue()));
            }
        if (m.get("facts") instanceof Map<?, ?> f) f.forEach((k, v) -> facts.put((String) k, (String) v));
        if (m.get("talk") instanceof List<?> t) t.forEach(s -> talk.add((String) s));
    }
}
