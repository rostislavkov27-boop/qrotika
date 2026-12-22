package ru.livingmind.mod;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.world.ForgeChunkManager;
import ru.livingmind.brain.Goal;
import ru.livingmind.brain.Mind;
import ru.livingmind.brain.MindStore;
import ru.livingmind.brain.Percept;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

/** Тело компаньона. Все изменения мира происходят здесь, в серверном потоке. */
public class CompanionEntity extends PathfinderMob {
    final SimpleContainer inventory = new SimpleContainer(36);
    final Body body = new Body(this);
    final Actions actions = new Actions(this);
    int hunger = 20;
    boolean enabled = true;
    UUID ownerId;
    String mindName = "Искра";
    private Mind mind;
    private ChunkPos forced;
    private long lastSpoke;

    public CompanionEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
        setDropChance(EquipmentSlot.MAINHAND, 0f); // в руке лишь копия предмета из инвентаря
    }

    static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 1).add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    private Path mindDir() {
        MinecraftServer server = ((ServerLevel) level()).getServer();
        return server.getWorldPath(LevelResource.ROOT).resolve("living_mind");
    }

    Mind mind() {
        if (mind == null) {
            mind = MindStore.load(mindDir(), mindName, random.nextLong());
            setCustomName(Component.literal(mindName));
            setCustomNameVisible(true);
        }
        return mind;
    }

    void saveMind() {
        if (mind == null || level().isClientSide) return;
        try {
            MindStore.save(mindDir(), mind);
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().error("Не удалось сохранить память {}", mindName, e);
        }
    }

    ServerPlayer owner() {
        if (ownerId == null) return null;
        ServerPlayer p = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(ownerId);
        return p != null && p.level() == level() ? p : null;
    }

    void say(String text) {
        ((ServerLevel) level()).getServer().getPlayerList()
                .broadcastSystemMessage(Component.literal("<" + mindName + "> " + text), false);
        lastSpoke = level().getGameTime();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        try {
            Mind m = mind();
            body.tick();
            keepChunkLoaded();
            if (!enabled) {
                getNavigation().stop();
                return;
            }
            if (tickCount % 10 == 1) {
                Percept p = Sense.look(this);
                Goal before = m.current;
                Goal now = m.think(p);
                actions.set(now);
                if (now != before && p.playerNear && now != Goal.IDLE && level().getGameTime() - lastSpoke > 1200)
                    say("Сейчас я " + now.title + ": " + m.reason + ".");
            }
            actions.tick();
        } catch (RuntimeException e) {
            // Ошибка ИИ не должна ронять сервер: отключаем компаньона и пишем в лог
            enabled = false;
            com.mojang.logging.LogUtils.getLogger().error("Сбой ИИ компаньона {}", mindName, e);
            say("У меня сбой. Подробности в логе; включить снова: /lm enable on");
        }
    }

    /** Держим область 3x3: иначе в соседнем чанке без игрока он перестанет «тикать». */
    private void keepChunkLoaded() {
        ChunkPos now = chunkPosition();
        if (now.equals(forced)) return;
        ChunkPos old = forced;
        forced = now;
        force(now, true);
        if (old != null)
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++)
                    if (Math.abs(old.x + x - now.x) > 1 || Math.abs(old.z + z - now.z) > 1)
                        ForgeChunkManager.forceChunk((ServerLevel) level(), LivingMindMod.ID, getUUID(), old.x + x, old.z + z, false, true);
    }

    private void force(ChunkPos c, boolean add) {
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++)
                ForgeChunkManager.forceChunk((ServerLevel) level(), LivingMindMod.ID, getUUID(), c.x + x, c.z + z, add, true);
    }

    private void releaseChunk() {
        if (forced != null && level() instanceof ServerLevel) force(forced, false);
        forced = null;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy()) releaseChunk();
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean result = super.hurt(source, amount);
        if (result && !level().isClientSide) mind().hurt(level().getGameTime(), source.getMsgId());
        return result;
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide) {
            mind().died(level().getGameTime(), source.getMsgId());
            Containers.dropContents(level(), blockPosition(), inventory);
            inventory.clearContent();
            saveMind();
            say("Я погиб. Позови меня снова: /lm spawn " + mindName + " — я всё буду помнить.");
        }
        super.die(source);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level().isClientSide && (ownerId == null || ownerId.equals(player.getUUID()) || player.hasPermissions(2)))
            openInventory(player);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    void openInventory(Player player) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new ChestMenu(MenuType.GENERIC_9x4, id, inv, inventory, 4),
                Component.literal("Инвентарь: " + mindName)));
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Inv", inventory.createTag());
        tag.putInt("Hunger", hunger);
        tag.putBoolean("Enabled", enabled);
        tag.putString("MindName", mindName);
        if (ownerId != null) tag.putUUID("OwnerId", ownerId);
        saveMind(); // память пишется вместе с автосохранением мира
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        inventory.fromTag(tag.getList("Inv", Tag.TAG_COMPOUND));
        hunger = tag.contains("Hunger") ? tag.getInt("Hunger") : 20;
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        if (tag.contains("MindName")) mindName = tag.getString("MindName");
        if (tag.hasUUID("OwnerId")) ownerId = tag.getUUID("OwnerId");
    }
}
