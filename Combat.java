package ru.livingmind.brain;

import java.util.List;

/** Трезвая оценка боя: отступать только тогда, когда действительно опасно. */
public final class Combat {
    public static double threat(String enemy) {
        return switch (enemy) {
            case "warden" -> 100;
            case "wither" -> 40;
            case "ravager", "piglin_brute", "elder_guardian" -> 6;
            case "vindicator", "evoker", "enderman" -> 2.6;
            case "witch", "blaze" -> 2;
            case "creeper" -> 1.7;
            case "skeleton", "stray", "pillager" -> 1.2;
            case "slime", "silverfish" -> 0.5;
            case "spider", "cave_spider" -> 0.9;
            default -> 1;
        };
    }

    public static double strength(double health, int armor, double weaponDamage, boolean shield) {
        double power = 1.3 + Math.max(0, weaponDamage - 1) / 2.5 + armor / 5.0 + (shield ? 1.2 : 0);
        return power * Math.min(1, health / 20);
    }

    public static boolean shouldRetreat(Percept p, double caution, boolean already) {
        if (p.health <= (already ? 11 : 6)) return true; // отдышаться, прежде чем возвращаться в бой
        double danger = p.enemies.stream().mapToDouble(Combat::threat).sum();
        if (p.enemies.isEmpty()) danger = p.threats;
        return danger > strength(p.health, p.armor, p.weaponDamage, p.count("shield") > 0) * (1.9 - caution * 0.6);
    }
}
