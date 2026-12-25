package ru.livingmind.brain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Отложенные сообщения: выходят не раньше своего тика и строго в порядке поступления. */
public final class ReplyQueue<T> {
    private record Item<T>(T value, long due) {}
    private final ArrayDeque<Item<T>> items = new ArrayDeque<>();
    private long lastDue;

    public synchronized void add(T value, long now, int delay) {
        // минимум 8 тиков между соседними репликами, чтобы не сыпались пачкой
        long due = items.isEmpty() ? now + delay : Math.max(now + delay, lastDue + 8);
        lastDue = due;
        items.add(new Item<>(value, due));
    }

    public synchronized List<T> take(long now) {
        List<T> out = new ArrayList<>();
        while (!items.isEmpty() && items.peek().due() <= now) out.add(items.poll().value());
        return out;
    }

    public synchronized void clear() {
        items.clear();
        lastDue = 0;
    }

    public synchronized boolean isEmpty() { return items.isEmpty(); }

    /** «Время набора текста»: от 0,8 до 3 секунд в зависимости от длины. */
    public static int typingDelay(String text) { return Math.min(60, 16 + text.length() / 4); }
}
