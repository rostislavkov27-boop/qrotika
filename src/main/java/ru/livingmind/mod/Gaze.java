package ru.livingmind.mod;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Куда смотреть. Занятия только просят взглянуть; выигрывает самая важная просьба,
 * а голова поворачивается с ограниченной скоростью.
 */
final class Gaze {
    static final int GLANCE = 1, NOTICE = 2, TALK = 3, WORK = 4;

    private final CompanionEntity me;
    private Vec3 point;
    private Entity entity;
    private int priority;
    private long until, nextGlance;

    Gaze(CompanionEntity me) { this.me = me; }

    void at(Vec3 p, int priority, int ticks) {
        if (!free(priority)) return;
        this.point = p;
        this.entity = null;
        keep(priority, ticks);
    }

    void at(Entity e, int priority, int ticks) {
        if (!free(priority)) return;
        this.entity = e;
        this.point = null;
        keep(priority, ticks);
    }

    private boolean free(int wanted) { return me.level().getGameTime() >= until || wanted >= priority; }

    private void keep(int wanted, int ticks) {
        priority = wanted;
        until = me.level().getGameTime() + ticks;
    }

    void tick() {
        long now = me.level().getGameTime();
        if (now < until) {
            Vec3 to = entity != null ? entity.getEyePosition() : point;
            if (to != null) look(to, priority >= WORK ? 22f : 12f);
            return;
        }
        Path path = me.getNavigation().getPath();
        if (path != null && !me.getNavigation().isDone()) {
            // В пути смотрит на несколько шагов вперёд, а не под ноги
            int i = Math.min(path.getNextNodeIndex() + 3, path.getNodeCount() - 1);
            if (i >= 0) {
                Vec3 ahead = Vec3.atBottomCenterOf(path.getNodePos(i)).add(0, me.getEyeHeight(), 0);
                if (ahead.distanceToSqr(me.getEyePosition()) > 2) look(ahead, 10f);
            }
            return;
        }
        if (now >= nextGlance) glance(now);
    }

    private void look(Vec3 to, float speed) {
        me.getLookControl().setLookAt(to.x, to.y, to.z, speed, speed);
    }

    /** Стоя без дела, оглядывается: на кого-нибудь рядом или просто по сторонам. */
    private void glance(long now) {
        nextGlance = now + 50 + me.getRandom().nextInt(90);
        List<LivingEntity> near = me.level().getEntitiesOfClass(LivingEntity.class, me.getBoundingBox().inflate(10, 3, 10),
                e -> e != me && e.isAlive() && me.hasLineOfSight(e));
        if (!near.isEmpty() && me.getRandom().nextFloat() < 0.45f) {
            at(near.get(me.getRandom().nextInt(near.size())), GLANCE, 30 + me.getRandom().nextInt(30));
            return;
        }
        double yaw = Math.toRadians(me.yBodyRot + me.getRandom().nextInt(141) - 70);
        double height = (me.getRandom().nextDouble() - 0.55) * 3;
        at(me.getEyePosition().add(-Math.sin(yaw) * 6, height, Math.cos(yaw) * 6), GLANCE, 25 + me.getRandom().nextInt(30));
    }
}
