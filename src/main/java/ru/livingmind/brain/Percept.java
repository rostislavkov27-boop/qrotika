package ru.livingmind.brain;

import java.util.HashMap;
import java.util.Map;

/** Снимок мира глазами компаньона. Заполняется адаптером Minecraft (или тестом). */
public final class Percept {
    public long time;                 // игровые тики
    public float health = 20, maxHealth = 20;
    public int hunger = 20;
    public boolean night, rain, tableNearby, playerNear, atHome, creeper;
    public int threats;
    public double threatDistance = 999;
    public String biome = "unknown", position = "0,0,0", playerPosition = "0,0,0";
    public final Map<String, Integer> inv = new HashMap<>();
    // Сколько материалов ещё не хватает начатой стройке (-1 = стройка не начата)
    public int buildPlanks = -1, buildDoors, buildFences, buildChests;

    public int count(String item) { return inv.getOrDefault(item, 0); }
    public boolean armed() { return count("stone_sword") > 0; }
    public boolean hasPickaxe() { return count("wood_pickaxe") + count("stone_pickaxe") > 0; }
}
