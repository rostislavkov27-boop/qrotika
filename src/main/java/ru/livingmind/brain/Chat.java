package ru.livingmind.brain;

import java.util.Locale;

/** Разбор русской (и простой английской) речи по ключевым словам. */
public final class Chat {
    public enum Intent {
        // команды и вопросы о деле: выполняются всегда без языковой модели
        FOLLOW, STAY, COME, STOP, EXPLORE, CAVE, BUILD, WOOD, STONE, IRON, FARM, COOK, GUARD, GIVE, MY_HOME,
        JUMP, CROUCH, DANCE, STATUS, WHY, REMEMBER, RECALL, INVENTORY, WHERE, PLANS, ABOUT_ME, MY_NAME,
        NOTE, SEE, POSITION,
        // разговор: отдаётся модели, если она есть
        GREET, HOW_ARE_YOU, GOOD, SAD, WHO, YOU_LIKE, JOKE, STORY, LOVE, BYE, NIGHT, MORNING, HELP, YES, NO,
        LAUGH, BORED, WEATHER, THANKS, SCOLD, UNKNOWN;

        public boolean smallTalk() { return ordinal() >= GREET.ordinal(); }
    }

    public record Parsed(Intent intent, boolean nearPlayerHome, String arg) {}

    private static boolean has(String t, String... keys) {
        for (String k : keys) if (t.contains(k)) return true;
        return false;
    }

    private static String after(String raw, String lower, String... keys) {
        for (String k : keys) {
            int i = lower.indexOf(k);
            if (i >= 0) return raw.substring(i + k.length()).replaceAll("^[\\s,:—-]+|[.!?\\s]+$", "");
        }
        return "";
    }

    public static Parsed parse(String raw, String lastTopic) {
        String lower = raw.toLowerCase(Locale.ROOT).replace('ё', 'е');
        String t = " " + lower.replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
        boolean near = has(t, "моим домом", "моего дома", "рядом со мной", "my house", "my home");

        // Личное: что запомнить о человеке
        String arg;
        if (!(arg = after(raw, lower, "меня зовут ")).isEmpty()) return new Parsed(Intent.NOTE, near, "имя=" + arg);
        if (!has(t, "тебя ") && !(arg = after(raw, lower, "я не люблю ")).isEmpty()) return new Parsed(Intent.NOTE, near, "не любит=" + arg);
        if (!has(t, "тебя ") && !(arg = after(raw, lower, "я люблю ", "мне нравится ", "мне нравятся ")).isEmpty())
            return new Parsed(Intent.NOTE, near, "любит=" + arg);
        if (!(arg = after(raw, lower, "запомни что ", "запомни, что ", "запомни ")).isEmpty()) return new Parsed(Intent.NOTE, near, "просил помнить=" + arg);
        if (has(t, "как меня зовут", "мое имя")) return new Parsed(Intent.MY_NAME, near, "");
        if (has(t, "обо мне", "про меня")) return new Parsed(Intent.ABOUT_ME, near, "");
        if (!(arg = after(raw, lower, "помнишь про ", "помнишь о ", "помнишь об ", "вспомни про ")).isEmpty()) return new Parsed(Intent.RECALL, near, arg);
        if (has(t, "где ты видел", "где видел", "где найти", " где тут", " где есть ")) return new Parsed(Intent.WHERE, near, t);
        return new Parsed(intent(t, lastTopic), near, t);
    }

    private static Intent intent(String t, String topic) {
        if (has(t, " стоп ", " отмена", " отбой", " хватит", " не надо", " свободен", " не ходи", " не строй", " stop ")) return Intent.STOP;
        if (has(t, "это мой дом", "мой дом здесь", "здесь мой дом", "тут мой дом", "this is my home")) return Intent.MY_HOME;
        if (has(t, " ферм", "огород", "посади", "пшениц", " farm")) return Intent.FARM;
        if (has(t, "постро", " строй", " build ")) {
            boolean house = has(t, " дом", "жилищ", "house", "home") || (has(t, " его ", " ее ") && "house".equals(topic));
            return house ? Intent.BUILD : Intent.UNKNOWN;
        }
        if (has(t, " дай ", " отдай", "поделись", " give ")) return Intent.GIVE;
        if (has(t, "охраняй", "защищай", "защити", "прикрой", " guard")) return Intent.GUARD;
        if (has(t, "пещер", " cave")) return Intent.CAVE;
        if (has(t, "за мной", "следуй", "со мной", "пошли", " follow")) return Intent.FOLLOW;
        if (has(t, "ко мне", "подойди", " сюда", " come ")) return Intent.COME;
        if (has(t, " стой ", " жди", "подожди", "останься", " stay ", " wait ")) return Intent.STAY;
        if (has(t, "исслед", "разведай", "разведк", " explore")) return Intent.EXPLORE;
        if (has(t, "приготовь", "пожарь", " cook")) return Intent.COOK;
        if (has(t, "желез", " iron")) return Intent.IRON;
        if (has(t, "дерев", "дров", "бревен", "бревна", " wood ")) return Intent.WOOD;
        if (has(t, " камн", " камен", " stone ")) return Intent.STONE;
        if (has(t, "прыгни", "попрыгай", " jump")) return Intent.JUMP;
        if (has(t, "присядь", "приседай", " crouch")) return Intent.CROUCH;
        if (has(t, "танцуй", "станцуй", " dance")) return Intent.DANCE;
        if (has(t, "почему", "зачем", " why ")) return Intent.WHY;
        if (has(t, "помнишь", "что было", "вспомни", "remember")) return Intent.REMEMBER;
        if (has(t, "инвентар", "что у тебя", "inventory")) return Intent.INVENTORY;
        if (has(t, "планы", " план ", "мечта", "что собираешься")) return Intent.PLANS;
        if (has(t, "что видишь", "что ты видишь", "что вокруг")) return Intent.SEE;
        if (has(t, "где ты", "твои координаты", "where are you")) return Intent.POSITION;
        if (has(t, "чем занима", "что делаешь", "what are you doing", "status")) return Intent.STATUS;
        if (has(t, "как дела", "как ты ", "как сам", "how are you")) return Intent.HOW_ARE_YOU;
        if (has(t, "спасибо", "молодец", "thank")) return Intent.THANKS;
        if (has(t, "дурак", "тупой", "глупый", "бесполезн", "stupid")) return Intent.SCOLD;
        if (has(t, "доброе утро", "с добрым утром")) return Intent.MORNING;
        if (has(t, "спокойной ночи", "доброй ночи", "я спать")) return Intent.NIGHT;
        if (has(t, "кто ты", "как тебя зовут", "расскажи о себе")) return Intent.WHO;
        if (has(t, "что ты любишь", "что тебе нравится", "любимый", "любимое")) return Intent.YOU_LIKE;
        if (has(t, "шутк", "анекдот", "пошути", "рассмеши")) return Intent.JOKE;
        if (has(t, "истори", "сказк", "расскажи что")) return Intent.STORY;
        if (has(t, "люблю тебя", "тебя люблю", "ты мой друг", "ты лучший")) return Intent.LOVE;
        if (has(t, " пока ", "до свидания", "до встречи", " bye ")) return Intent.BYE;
        if (has(t, "что умеешь", "помощь", " help ", "что ты можешь")) return Intent.HELP;
        if (has(t, "погод", "дождь")) return Intent.WEATHER;
        if (has(t, " скучно", "нечего делать")) return Intent.BORED;
        if (has(t, "грустно", "плохо", "устал", "печаль")) return Intent.SAD;
        if (has(t, " хорошо ", " норм", " отлично", " супер", " прекрасно")) return Intent.GOOD;
        if (has(t, "хаха", "ахах", " лол", " ахх", " lol")) return Intent.LAUGH;
        if (t.equals(" да ") || t.equals(" ага ") || t.equals(" давай ") || t.equals(" ок ")) return Intent.YES;
        if (t.equals(" нет ") || t.equals(" не ")) return Intent.NO;
        if (has(t, "привет", "здравствуй", "здорово", " салам", " хай ", " ку ", " hello", " hi ")) return Intent.GREET;
        return Intent.UNKNOWN;
    }
}
