package ru.livingmind.mod;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;

/** Обычный моб разворачивается до 90° за тик. Здесь поворот ограничен, а на крутом вираже он притормаживает. */
final class SmoothMoveControl extends MoveControl {
    private static final float MAX_TURN = 20f;

    SmoothMoveControl(Mob mob) { super(mob); }

    @Override
    public void tick() {
        float before = mob.getYRot();
        super.tick();
        float turn = Mth.wrapDegrees(mob.getYRot() - before);
        mob.setYRot(before + Mth.clamp(turn, -MAX_TURN, MAX_TURN));
        if (Math.abs(turn) > 70f) mob.setSpeed(mob.getSpeed() * 0.55f);
    }
}
