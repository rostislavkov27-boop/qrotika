package ru.livingmind.brain;

/** Один шаг поручения. base — сколько предметов было в начале (для проверки результата). */
public final class Job {
    public enum Kind { EQUIP, WOOD, STONE, IRON, HUNT, COOK, BUILD, GIVE, FARM, FOLLOW, STAY, COME, GUARD, EXPLORE }

    public final Kind kind;
    public final String target;
    public final int count;
    public int done, fails, base = -1;

    public Job(Kind kind, String target, int count) {
        this.kind = kind;
        this.target = target;
        this.count = count;
    }

    public Goal goal() {
        return switch (kind) {
            case EQUIP -> Goal.EQUIP; case WOOD -> Goal.STOCK_WOOD; case STONE -> Goal.STOCK_STONE;
            case IRON -> Goal.IRON_AGE; case HUNT -> Goal.HUNT; case COOK -> Goal.COOK; case BUILD -> Goal.BUILD_HOUSE;
            case GIVE -> Goal.GIVE; case FARM -> Goal.FARM; case FOLLOW -> Goal.FOLLOW; case STAY -> Goal.STAY;
            case COME -> Goal.COME; case GUARD -> Goal.GUARD; case EXPLORE -> Goal.EXPLORE;
        };
    }

    public String describe() {
        return switch (kind) {
            case EQUIP -> "взять " + Words.item(target);
            case WOOD -> "нарубить " + count + " брёвен";
            case STONE -> "добыть " + count + " камня";
            case IRON -> "заняться железом";
            case HUNT -> "добыть: " + Words.animal(target) + " ×" + count;
            case COOK -> "приготовить мясо";
            case BUILD -> "построить";
            case GIVE -> "отдать тебе " + Words.item(target);
            case FARM -> "заняться фермой";
            case FOLLOW -> "идти за тобой";
            case STAY -> "ждать здесь";
            case COME -> "подойти к тебе";
            case GUARD -> "охранять тебя";
            case EXPLORE -> "разведать местность";
        };
    }
}
