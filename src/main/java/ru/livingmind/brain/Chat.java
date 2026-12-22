package ru.livingmind.brain;

import java.util.Locale;

/** Разбор русской (и простой английской) речи без нейросети. */
public final class Chat {
    public enum Intent { GREET, STATUS, WHY, REMEMBER, INVENTORY, FOLLOW, STAY, COME, STOP, EXPLORE, CAVE,
        BUILD, WOOD, STONE, MY_HOME, THANKS, SCOLD, UNKNOWN }

    public static final class Parsed {
        public final Intent intent;
        public final boolean nearPlayerHome;
        Parsed(Intent i, boolean near) { intent = i; nearPlayerHome = near; }
    }

    private static boolean has(String t, String... keys) {
        for (String k : keys) if (t.contains(k)) return true;
        return false;
    }

    public static Parsed parse(String raw, String lastTopic) {
        String t = " " + raw.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
        boolean near = has(t, "моим домом", "моего дома", "рядом со мной", "my house", "my home");
        return new Parsed(intent(t, lastTopic), near);
    }

    private static Intent intent(String t, String topic) {
        if (has(t, " стоп ", " отмена", " отбой", " хватит", " не надо", " свободен", " не ходи", " не строй", " stop ")) return Intent.STOP;
        if (has(t, "это мой дом", "мой дом здесь", "здесь мой дом", "тут мой дом", "this is my home")) return Intent.MY_HOME;
        if (has(t, "постро", " строй", " build ")) {
            boolean house = has(t, " дом", "жилищ", "house", "home")
                    || (has(t, " его ", " ее ") && "house".equals(topic));
            return house ? Intent.BUILD : Intent.UNKNOWN;
        }
        if (has(t, "пещер", " cave")) return Intent.CAVE;
        if (has(t, "за мной", "следуй", "со мной", "пошли", " follow")) return Intent.FOLLOW;
        if (has(t, "ко мне", "подойди", " сюда", " come ")) return Intent.COME;
        if (has(t, " стой ", " жди", "подожди", "останься", " stay ", " wait ")) return Intent.STAY;
        if (has(t, "исслед", "разведай", "разведк", " explore")) return Intent.EXPLORE;
        if (has(t, "дерев", "дров", "бревен", "бревна", " wood ")) return Intent.WOOD;
        if (has(t, " камн", " камен", " stone ")) return Intent.STONE;
        if (has(t, "почему", "зачем", " why ")) return Intent.WHY;
        if (has(t, "помнишь", "что было", "вспомни", "remember")) return Intent.REMEMBER;
        if (has(t, "инвентар", "что у тебя", "inventory")) return Intent.INVENTORY;
        if (has(t, "чем занима", "что делаешь", "как дела", "как ты ", "what are you doing", "status")) return Intent.STATUS;
        if (has(t, "спасибо", "молодец", "отлично", "thank")) return Intent.THANKS;
        if (has(t, "дурак", "тупой", "глупый", "бесполезн", "stupid")) return Intent.SCOLD;
        if (has(t, "привет", "здравствуй", "здорово", " hello", " hi ")) return Intent.GREET;
        return Intent.UNKNOWN;
    }
}
