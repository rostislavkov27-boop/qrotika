package ru.livingmind.brain;

/** Все занятия, между которыми выбирает ИИ. */
public enum Goal {
    FLEE("убегаю от опасности"), FIGHT("защищаюсь"), EAT("ем"), FIND_FOOD("ищу еду"),
    RETURN_HOME("возвращаюсь домой"), REST("отдыхаю дома"), BUILD_HOUSE("строю дом"),
    GET_TOOLS("делаю инструменты"), STOCK_WOOD("заготавливаю дерево"), STOCK_STONE("добываю камень"),
    STORE_ITEMS("раскладываю запасы"), EXPLORE("исследую местность"), VISIT_PLAYER("иду тебя навестить"),
    IRON_AGE("кую железное снаряжение"), COOK("готовлю еду"), FARM("занимаюсь фермой"),
    GUARD("охраняю тебя"), GIVE("несу тебе вещи"), HUNT("охочусь"), EQUIP("подбираю инструмент"), FOLLOW("иду за тобой"), STAY("жду на месте"), COME("иду к тебе"), IDLE("осматриваюсь");

    public final String title;
    Goal(String title) { this.title = title; }
}
