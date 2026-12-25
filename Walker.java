package ru.livingmind.mod;

import net.minecraft.world.phys.Vec3;

/**
 * Единственное место, откуда отдаются команды на ходьбу.
 * Путь строится заново, только когда цель действительно сместилась или путь закончился:
 * частая перестройка заставляет моба дёргаться назад к центру блока.
 * Скорости подобраны под игрока: шаг около 4,3 блока в секунду, бег около 5,6.
 */
final class Walker {
    private static final double WALK = 1.05, RUN = 0.92; // при беге ещё действует игровая надбавка спринта +30%

    private final CompanionEntity me;
    private Vec3 target;
    private long nextPath;

    Walker(CompanionEntity me) { this.me = me; }

    void go(Vec3 to, boolean run) {
        boolean modeChanged = me.isSprinting() != run;
        if (modeChanged) me.setSprinting(run);
        long now = me.level().getGameTime();
        boolean moved = target == null || target.distanceToSqr(to) > 2.25;
        if (!me.getNavigation().isDone() && !moved && !modeChanged) return;
        if (now < nextPath && !modeChanged) return;
        nextPath = now + 10;
        target = to;
        me.getNavigation().moveTo(to.x, to.y, to.z, run ? RUN : WALK);
    }

    boolean idle() { return me.getNavigation().isDone(); }

    void stop() {
        target = null;
        nextPath = 0;
        me.setSprinting(false);
        me.getNavigation().stop();
    }
}
