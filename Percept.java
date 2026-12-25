package ru.livingmind.brain;

import java.util.*;

/** Снимок мира глазами компаньона. Заполняется адаптером Minecraft (или тестом). */
public final class Percept {
    public long time;                 // игровые тики
    public float health = 20, maxHealth = 20;
    public int hunger = 20;
    public boolean night, rain, tableNearby, playerNear, atHome, creeper;
    public boolean furnaceNearby;
    public int farmRipe;
    public final Set<String> worn = new HashSet<>();      // надетая броня: helmet, chestplate...
    public final List<String> sees = new ArrayList<>();   // что сейчас видно вокруг
    public final List<String> enemies = new ArrayList<>(); // виды врагов рядом
    public int armor, buildBlocks = -1;
    public double weaponDamage = 1;
    public int threats;
    public double threatDistance = 999;
    public String biome = "unknown", position = "0,0,0", playerPosition = "0,0,0";
    public final Map<String, Integer> inv = new HashMap<>();
    // Сколько материалов ещё не хватает начатой стройке (-1 = стройка не начата)
    public int buildDoors, buildFences, buildChests;

    public int count(String item) { return inv.getOrDefault(item, 0); }
    public boolean armed() { return count("stone_sword") + count("iron_sword") + count("axe") > 0; }
    public boolean hasPickaxe() { return count("wood_pickaxe") + count("stone_pickaxe") + count("iron_pickaxe") > 0; }
}
