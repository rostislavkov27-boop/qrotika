package ru.livingmind.brain;

/** Решает, когда компаньону самому подать голос. */
public final class Chatter {
    private boolean started, night, rain;
    private long nextAllowed, nextIdle;

    /** Возвращает ключ реплики или null. level: quiet, normal, talkative. */
    public String remark(Percept p, String level) {
        if (!started) {
            started = true;
            night = p.night;
            rain = p.rain;
            nextIdle = p.time + 2400;
            return null;
        }
        String key = null;
        if (p.night != night) key = p.night ? "remark_night" : "remark_morning";
        else if (p.rain && !rain) key = "remark_rain";
        else if (p.health < 7) key = "remark_hurt";
        else if (p.hunger < 7 && p.count("food") == 0) key = "remark_hungry";
        else if (p.playerNear && p.time >= nextIdle) key = "remark_idle";
        night = p.night;
        rain = p.rain;
        if (key == null || level.equals("quiet") || p.time < nextAllowed) return null;
        boolean talkative = level.equals("talkative");
        nextAllowed = p.time + (talkative ? 600 : 1800);
        nextIdle = p.time + (talkative ? 1800 : 6000);
        return key;
    }
}
