package ru.livingmind.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import ru.livingmind.brain.Blueprint;
import ru.livingmind.brain.Percept;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    static BlockPos furnace(CompanionEntity me) {
        BlockPos c = me.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-6, -2, -6), c.offset(6, 2, 6)))
            if (me.level().getBlockState(p).is(Blocks.FURNACE)) return p.immutable();
        return null;
    }

    private static final Map<String, String> MOBS = Map.ofEntries(
            Map.entry("zombie", "зомби"), Map.entry("skeleton", "скелет"), Map.entry("creeper", "крипер"),
            Map.entry("spider", "паук"), Map.entry("enderman", "эндермен"), Map.entry("witch", "ведьма"),
            Map.entry("cow", "корова"), Map.entry("pig", "свинья"), Map.entry("sheep", "овца"),
            Map.entry("chicken", "курица"), Map.entry("rabbit", "кролик"), Map.entry("wolf", "волк"),
            Map.entry("horse", "лошадь"), Map.entry("villager", "житель"), Map.entry("bat", "летучая мышь"));

    /** Замечает важное рядом и запоминает, где это было. Только то, что действительно видно. */
    static void observe(CompanionEntity me) {
        ServerLevel level = (ServerLevel) me.level();
        Map<String, BlockPos> found = new LinkedHashMap<>();
        BlockPos c = me.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-10, -4, -10), c.offset(10, 6, 10))) {
            if (!level.hasChunkAt(p)) continue;
            BlockState s = level.getBlockState(p);
            String what = s.is(BlockTags.IRON_ORES) ? "железо" : s.is(BlockTags.COAL_ORES) ? "уголь"
                    : s.is(BlockTags.DIAMOND_ORES) ? "алмазы" : s.is(BlockTags.GOLD_ORES) ? "золото"
                    : s.is(Blocks.WATER) ? "вода" : s.is(Blocks.LAVA) ? "лава" : s.is(Blocks.SPAWNER) ? "спавнер" : null;
            if (what == null || found.containsKey(what)) continue;
            for (Direction d : Direction.values())
                if (level.getBlockState(p.relative(d)).isAir()) {
                    found.put(what, p.immutable());
                    break;
                }
        }
        if (!level.getEntitiesOfClass(Villager.class, me.getBoundingBox().inflate(24, 8, 24)).isEmpty())
            found.put("деревня", c);
        me.seen.clear();
        found.forEach((what, pos) -> {
            me.seen.add(what);
            if (me.mind().memory.fact("место " + what) != null) return;
            me.mind().memory.learn("место " + what, text(pos));
            me.mind().memory.remember(level.getGameTime(), "discovery", "Увидел: " + what + " около " + text(pos), 6);
            if (what.equals("алмазы") || what.equals("деревня") || what.equals("спавнер"))
                me.say("Смотри, что я нашёл: " + what + " (" + text(pos) + ")!");
        });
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
        for (Monster m : threats) {
            var key = ForgeRegistries.ENTITY_TYPES.getKey(m.getType());
            p.enemies.add(key == null ? "" : key.getPath());
        }
        p.armor = me.getArmorValue();
        p.weaponDamage = 1 + Body.damageOf(me.body.weapon());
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
        if (me.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD)) p.inv.merge("shield", 1, Integer::sum);
        p.tableNearby = table(me) != null;
        p.furnaceNearby = furnace(me) != null;
        BlockPos farm = pos(me.mind().memory.fact("farm"));
        if (farm != null)
            for (BlockPos q : BlockPos.betweenClosed(farm.offset(-3, 1, -3), farm.offset(3, 1, 3))) {
                BlockState s = level.getBlockState(q);
                if (s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s)) p.farmRipe++;
            }
        String[] armor = {"boots", "leggings", "chestplate", "helmet"};
        EquipmentSlot[] slots = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
        for (int i = 0; i < slots.length; i++)
            if (!me.getItemBySlot(slots[i]).isEmpty()) p.worn.add(armor[i]);
        Map<String, Integer> around = new LinkedHashMap<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, me.getBoundingBox().inflate(16, 6, 16),
                e -> e != me && e.isAlive() && me.hasLineOfSight(e))) {
            var key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            String id = key == null ? "существо" : key.getPath();
            around.merge(id.equals("player") ? "игрок" : MOBS.getOrDefault(id, id), 1, Integer::sum);
        }
        around.forEach((name, n) -> p.sees.add(n > 1 ? name + " ×" + n : name));
        p.sees.addAll(me.seen);
        BlockPos home = pos(me.mind().memory.fact("home"));
        p.atHome = home != null && me.blockPosition().distSqr(home) <= 12;

        BlockPos site = pos(me.mind().memory.fact("site"));
        if (site != null && home == null) {
            p.buildBlocks = 0;
            for (Blueprint.Part part : me.mind().blueprint().parts) {
                if (!level.getBlockState(site.offset(part.x(), part.y(), part.z())).canBeReplaced()) continue;
                switch (part.role()) {
                    case FLOOR, CORNER, WALL, ROOF -> p.buildBlocks++;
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
