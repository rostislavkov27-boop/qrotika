package ru.livingmind.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import ru.livingmind.brain.Blueprint;
import ru.livingmind.brain.Percept;

import java.util.Comparator;
import java.util.List;

/** Восприятие: превращает мир Minecraft в Percept для мозга. */
final class Sense {
    static List<Monster> threats(CompanionEntity me) {
        List<Monster> list = me.level().getEntitiesOfClass(Monster.class, me.getBoundingBox().inflate(14, 6, 14),
                m -> m.isAlive() && (m.getTarget() == me || (!(m instanceof NeutralMob) && me.hasLineOfSight(m))));
        list.sort(Comparator.comparingDouble(me::distanceToSqr));
        return list;
    }

    static BlockPos table(CompanionEntity me) {
        BlockPos c = me.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-6, -2, -6), c.offset(6, 2, 6)))
            if (me.level().getBlockState(p).is(Blocks.CRAFTING_TABLE)) return p.immutable();
        return null;
    }

    static String text(BlockPos p) { return p.getX() + "," + p.getY() + "," + p.getZ(); }

    static BlockPos pos(String s) {
        if (s == null) return null;
        String[] a = s.split(",");
        return new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
    }

    static Percept look(CompanionEntity me) {
        ServerLevel level = (ServerLevel) me.level();
        Percept p = new Percept();
        p.time = level.getGameTime();
        p.health = me.getHealth();
        p.maxHealth = me.getMaxHealth();
        p.hunger = me.hunger;
        p.night = level.isNight();
        p.rain = level.isRaining();
        p.position = text(me.blockPosition());
        p.biome = level.getBiome(me.blockPosition()).unwrapKey().map(k -> k.location().getPath()).orElse("unknown");

        List<Monster> threats = threats(me);
        p.threats = threats.size();
        if (!threats.isEmpty()) {
            p.threatDistance = me.distanceTo(threats.get(0));
            p.creeper = threats.get(0) instanceof Creeper;
        }
        Player owner = me.owner();
        if (owner != null) {
            p.playerPosition = text(owner.blockPosition());
            p.playerNear = me.distanceTo(owner) < 16;
        }
        for (String id : Body.IDS) {
            int n = me.body.count(id);
            if (n > 0) p.inv.put(id, n);
        }
        p.tableNearby = table(me) != null;
        BlockPos home = pos(me.mind().memory.fact("home"));
        p.atHome = home != null && me.blockPosition().distSqr(home) <= 9;

        BlockPos site = pos(me.mind().memory.fact("site"));
        if (site != null && home == null) {
            p.buildPlanks = 0;
            for (Blueprint.Part part : me.mind().blueprint().parts) {
                if (!level.getBlockState(site.offset(part.x(), part.y(), part.z())).canBeReplaced()) continue;
                switch (part.role()) {
                    case WALL, ROOF -> p.buildPlanks++;
                    case DOOR -> p.buildDoors++;
                    case WINDOW -> p.buildFences++;
                    case CHEST -> p.buildChests++;
                    default -> { }
                }
            }
        }
        return p;
    }
}
