package ru.livingmind.brain;

import java.util.*;

/** Обучение на результатах: успехи и неудачи меняют оценку способа, повторная неудача даёт паузу. */
public final class Experience {
    private static final class Stat { int ok, fail, streak; long blockedUntil; String lastError = ""; }
    private final Map<String, Stat> stats = new LinkedHashMap<>();

    public void record(String key, boolean ok, String why, long time) {
        Stat s = stats.computeIfAbsent(key, k -> new Stat());
        if (ok) { s.ok++; s.streak = 0; s.blockedUntil = 0; return; }
        s.fail++;
        s.streak++;
        s.lastError = why;
        // 30 с, 1 мин, 2 мин ... максимум 16 мин: никаких бесконечных повторов
        s.blockedUntil = time + (600L << Math.min(5, s.streak - 1));
    }

    /** Отложить занятие, в котором сейчас нечего делать. Это не ошибка. */
    public void pause(String key, long until) {
        stats.computeIfAbsent(key, k -> new Stat()).blockedUntil = until;
    }

    public boolean blocked(String key, long time) {
        Stat s = stats.get(key);
        return s != null && s.blockedUntil > time;
    }

    /** Множитель привлекательности 0.5..1.5; без опыта ровно 1. */
    public double weight(String key) {
        Stat s = stats.get(key);
        return s == null ? 1.0 : 0.5 + (s.ok + 1.0) / (s.ok + s.fail + 2.0);
    }

    /** Выбор из двух способов: тот, что не на паузе и чаще получался. */
    public String best(String first, String second, long time) {
        boolean a = blocked(first, time), b = blocked(second, time);
        if (a != b) return a ? second : first;
        return weight(second) > weight(first) ? second : first;
    }

    public List<String> describe() {
        List<String> out = new ArrayList<>();
        stats.forEach((k, s) -> out.add(k + ": успехов " + s.ok + ", неудач " + s.fail
                + (s.lastError.isEmpty() ? "" : " (последняя причина: " + s.lastError + ")")));
        return out;
    }

    Map<String, Object> save() {
        Map<String, Object> m = new LinkedHashMap<>();
        stats.forEach((k, s) -> m.put(k, List.of(s.ok, s.fail, s.streak, s.blockedUntil, s.lastError)));
        return m;
    }

    void load(Map<?, ?> m) {
        stats.clear();
        m.forEach((k, v) -> {
            List<?> l = (List<?>) v;
            Stat s = new Stat();
            s.ok = ((Number) l.get(0)).intValue();
            s.fail = ((Number) l.get(1)).intValue();
            s.streak = ((Number) l.get(2)).intValue();
            s.blockedUntil = ((Number) l.get(3)).longValue();
            s.lastError = (String) l.get(4);
            stats.put((String) k, s);
        });
    }
}
