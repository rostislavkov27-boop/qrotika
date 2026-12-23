package ru.livingmind.brain;

import java.util.*;

public final class Percept {
    public long time;
    public float health = 20, maxHealth = 20;
    public int hunger = 20;
    public boolean night, rain, tableNearby, playerNear, atHome, creeper;
    public boolean furnaceNearby;
    public int farmRipe;
    public final Set<String> worn = new HashSet<>();
    public final List<String> sees = new ArrayList<>();
    public int threats;
    public double threatDistance = 999;
    public String biome = "unknown", position = "0,0,0", playerPosition = "0,0,0";
    public final Map<String, Integer> inv = new HashMap<>();
    public int buildPlanks = -1, buildDoors, buildFences, buildChests;

    public int count(String item) { return inv.getOrDefault(item, 0); }
    public boolean armed() { return count("stone_sword") + count("iron_sword") > 0; }
    public boolean hasPickaxe() { return count("wood_pickaxe") + count("stone_pickaxe") + count("iron_pickaxe") > 0; }
}
