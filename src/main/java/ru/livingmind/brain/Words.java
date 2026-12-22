package ru.livingmind.brain;

import java.util.Map;

/** Русские названия внутренних предметов. */
public final class Words {
    private static final Map<String, String> ITEMS = Map.ofEntries(
            Map.entry("log", "брёвна"), Map.entry("planks", "доски"), Map.entry("stick", "палки"),
            Map.entry("table", "верстак"), Map.entry("cobble", "камень"), Map.entry("coal", "уголь"),
            Map.entry("wood_pickaxe", "деревянную кирку"), Map.entry("stone_pickaxe", "каменную кирку"),
            Map.entry("stone_sword", "каменный меч"), Map.entry("door", "дверь"), Map.entry("fence", "забор"),
            Map.entry("torch", "факелы"), Map.entry("chest", "сундук"), Map.entry("food", "еда"));

    public static String item(String id) { return ITEMS.getOrDefault(id, id); }
}
