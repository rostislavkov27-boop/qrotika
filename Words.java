package ru.livingmind.brain;

import java.util.Map;

/** Русские названия внутренних предметов. */
public final class Words {
    private static final Map<String, String> ITEMS = Map.ofEntries(
            Map.entry("log", "брёвна"), Map.entry("planks", "доски"), Map.entry("stick", "палки"),
            Map.entry("table", "верстак"), Map.entry("cobble", "камень"), Map.entry("coal", "уголь"),
            Map.entry("wood_pickaxe", "деревянную кирку"), Map.entry("stone_pickaxe", "каменную кирку"),
            Map.entry("stone_sword", "каменный меч"), Map.entry("door", "дверь"), Map.entry("fence", "забор"),
            Map.entry("torch", "факелы"), Map.entry("axe", "топор"), Map.entry("shield", "щит"),
            Map.entry("shovel", "лопату"), Map.entry("furnace", "печь"), Map.entry("raw_iron", "железную руду"),
            Map.entry("iron_ingot", "железные слитки"), Map.entry("iron_pickaxe", "железную кирку"),
            Map.entry("iron_sword", "железный меч"), Map.entry("iron_chestplate", "железный нагрудник"),
            Map.entry("iron_leggings", "железные поножи"), Map.entry("iron_helmet", "железный шлем"),
            Map.entry("iron_boots", "железные ботинки"), Map.entry("hoe", "мотыгу"), Map.entry("bread", "хлеб"),
            Map.entry("wheat", "пшеницу"), Map.entry("seeds", "семена"), Map.entry("raw_meat", "сырое мясо"),
            Map.entry("cooked_meat", "жареное мясо"), Map.entry("chest", "сундук"), Map.entry("food", "еда"));

    public static String animal(String id) {
        return switch (id) {
            case "sheep" -> "овца"; case "cow" -> "корова"; case "pig" -> "свинья";
            case "chicken" -> "курица"; case "rabbit" -> "кролик"; default -> "дичь";
        };
    }

    public static String item(String id) { return ITEMS.getOrDefault(id, id); }
}
