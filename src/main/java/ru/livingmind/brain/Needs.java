package ru.livingmind.brain;

/** Внутренние потребности 0..100, растут и гаснут в зависимости от происходящего. */
public final class Needs {
    public double explore = 30, social = 20, comfort = 10;

    void update(Percept p, Goal current) {
        explore = clamp(explore + (current == Goal.EXPLORE ? -2.0 : 0.25));
        social = clamp(social + (p.playerNear ? -1.0 : 0.15));
        comfort = clamp(comfort + (p.atHome ? -2.0 : p.night ? 1.0 : 0.1));
    }

    private static double clamp(double v) { return Math.max(0, Math.min(100, v)); }
}
