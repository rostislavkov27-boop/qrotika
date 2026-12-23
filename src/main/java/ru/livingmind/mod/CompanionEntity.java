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
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.BlockPos;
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
import ru.livingmind.brain.Chat;
import ru.livingmind.brain.Chatter;
import ru.livingmind.brain.Config;
import ru.livingmind.brain.Goal;
import ru.livingmind.brain.Llm;
import ru.livingmind.brain.Talk;
import ru.livingmind.brain.Mind;
import ru.livingmind.brain.MindStore;
import ru.livingmind.brain.Percept;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.nio.file.Path;
import java.util.UUID;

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
    private long lastSpoke, lastReaction;
    final List<String> seen = new ArrayList<>();
    private final Chatter chatter = new Chatter();
    private Percept lastPercept;
    private Chat.Intent gesture;
    private int gestureTicks, ownerTicks;
    private boolean greeted, aiBusy, aiWarned;

    private float targetYaw = 0, targetPitch = 0;

    public CompanionEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
        for (EquipmentSlot slot : EquipmentSlot.values()) setDropChance(slot, 0f);
        this.targetYaw = getYRot();
        this.targetPitch = getXRot();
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
            Mind loaded = mind;
            loaded.history = query -> {
                try {
                    return MindStore.search(mindDir(), loaded, query, 3);
                } catch (IOException e) {
                    return List.of();
                }
            };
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
        mind().spoke(text);
    }

    void hear(ServerPlayer player, String text) {
        String who = player.getGameProfile().getName();
        Percept p = Sense.look(this);
        Mind.Reply reply = mind().hear(who, text, p);
        if (reply.free() && Settings.get().aiOn() && !aiBusy) askModel(who, text, p, reply.text());
        else say(reply.text());
    }

    private void askModel(String who, String text, Percept p, String fallback) {
        Config config = Settings.get();
        Mind m = mind();
        String system = Talk.system(m, p, who, m.history.apply(text));
        MinecraftServer server = ((ServerLevel) level()).getServer();
        aiBusy = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                return Llm.ask(config, system, text);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, Settings.AI).whenComplete((raw, error) -> server.execute(() -> {
            aiBusy = false;
            if (!isAlive()) return;
            if (error != null) {
                com.mojang.logging.LogUtils.getLogger().warn("Языковая модель недоступна: {}", error.getMessage());
                if (!aiWarned) say("(Не могу связаться с ИИ-моделью, отвечаю сам. Проверка: /lm ai)");
                aiWarned = true;
                say(fallback);
                return;
            }
            aiWarned = false;
            Talk.Answer answer = Talk.split(raw);
            say(answer.text().isEmpty() ? fallback : answer.text());
            if (answer.action() != null) {
                Goal before = m.order;
                String result = m.act(answer.action(), who, Sense.look(this));
                if (m.order == before && answer.action().ordinal() >= Chat.Intent.EXPLORE.ordinal()
                        && answer.action().ordinal() <= Chat.Intent.COOK.ordinal()) say(result);
            }
        }));
    }

    void react(String key, String player) {
        if (!enabled || level().getGameTime() - lastReaction < 200) return;
        lastReaction = level().getGameTime();
        mind().memory.remember(level().getGameTime(), "player", switch (key) {
            case "player_death" -> player + " погиб";
            case "player_diamond" -> player + " добыл алмазы";
            default -> player + " получил достижение";
        }, 6);
        say(mind().phrase(key, player, lastPercept != null ? lastPercept : Sense.look(this)));
    }

    private void socialize() {
        ServerPlayer owner = owner();
        if (owner == null) {
            ownerTicks = 0;
            greeted = false;
            return;
        }
        if (lastPercept == null) return;
        String who = owner.getGameProfile().getName();
        ownerTicks += 40;
        if (!greeted && ownerTicks >= 120) {
            greeted = true;
            say(mind().phrase("player_join", who, lastPercept));
            return;
        }
        String key = chatter.remark(lastPercept, Settings.get().chatter);
        if (key != null && level().getGameTime() - lastSpoke > 200 + random.nextInt(80)) say(mind().phrase(key, who, lastPercept));
    }

    private void gestures() {
        if (mind().gesture != null) {
            gesture = mind().gesture;
            mind().gesture = null;
            gestureTicks = gesture == Chat.Intent.DANCE ? 100 : 30;
        }
        if (gesture == null) return;
        if (--gestureTicks <= 0) {
            gesture = null;
            setPose(Pose.STANDING);
            return;
        }
        if (gesture != Chat.Intent.JUMP) setPose(gestureTicks / 6 % 2 == 0 ? Pose.CROUCHING : Pose.STANDING);
        if (gesture != Chat.Intent.CROUCH && gestureTicks % 14 == 0 && onGround()) getJumpControl().jump();
        if (gesture == Chat.Intent.DANCE) {
            setYRot(getYRot() + 18);
            setYBodyRot(getYRot());
        }
    }

    private void lightUp() {
        BlockPos pos = blockPosition();
        if (level().canSeeSky(pos) || level().getBrightness(LightLayer.BLOCK, pos) >= 5) return;
        BlockState ground = level().getBlockState(pos.below());
        if (!ground.is(BlockTags.BASE_STONE_OVERWORLD) && !ground.is(BlockTags.DIRT)) return;
        if (!level().getBlockState(pos).isAir() || body.find("torch").isEmpty()) return;
        level().setBlock(pos, Blocks.TORCH.defaultBlockState(), 3);
        body.remove("torch", 1);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        try {
            Mind m = mind();
            body.tick();
            keepChunkLoaded();
            gestures();

            float diffYaw = targetYaw - getYRot();
            while (diffYaw < -180) diffYaw += 360;
            while (diffYaw > 180) diffYaw -= 360;
            setYRot(getYRot() + diffYaw * 0.14f);

            float diffPitch = targetPitch - getXRot();
            while (diffPitch < -180) diffPitch += 360;
            while (diffPitch > 180) diffPitch -= 360;
            setXRot(getXRot() + diffPitch * 0.14f);

            ServerPlayer owner = owner();
            if (tickCount % 20 == 0) {
                if (owner != null && !enabled) {
                    net.minecraft.world.phys.Vec3 eyes = owner.getEyePosition();
                    net.minecraft.world.phys.Vec3 my = getEyePosition();
                    double dx = eyes.x - my.x, dz = eyes.z - my.z;
                    targetYaw = (float) (Math.toDegrees(Math.atan2(-dz, dx)) - 90.0);
                    targetPitch = (float) (-Math.toDegrees(Math.atan2(eyes.y - my.y, Math.sqrt(dx * dx + dz * dz))));
                    targetPitch = Math.clamp(targetPitch, -40, 40);
                } else if (owner != null && m.current == Goal.IDLE && distanceTo(owner) < 10 && tickCount % 60 == 0) {
                    net.minecraft.world.phys.Vec3 eyes = owner.getEyePosition();
                    net.minecraft.world.phys.Vec3 my = getEyePosition();
                    double dx = eyes.x - my.x, dz = eyes.z - my.z;
                    targetYaw = (float) (Math.toDegrees(Math.atan2(-dz, dx)) - 90.0);
                    targetPitch = (float) (-Math.toDegrees(Math.atan2(eyes.y - my.y, Math.sqrt(dx * dx + dz * dz))));
                    targetPitch = Math.clamp(targetPitch, -30, 30);
                } else if (tickCount % 100 == 0 && m.current == Goal.IDLE) {
                    targetYaw = getYRot() + (random.nextFloat() - 0.5f) * 80f;
                    targetPitch = getXRot() + (random.nextFloat() - 0.5f) * 30f;
                    targetPitch = Math.clamp(targetPitch, -45, 45);
                }
            }

            if (!enabled) {
                getNavigation().stop();
                return;
            }
            if (tickCount % 10 == 1) {
                Percept p = Sense.look(this);
                lastPercept = p;
                Goal before = m.current;
                Goal now = m.think(p);
                actions.set(now);
                if (now != before && p.playerNear && now != Goal.IDLE && level().getGameTime() - lastSpoke > 1200)
                    say("Сейчас я " + now.title + ": " + m.reason + ".");
            }
            actions.tick();
            if (tickCount % 200 == 5) Sense.observe(this);
            if (tickCount % 40 == 3) {
                socialize();
                lightUp();
            }
        } catch (RuntimeException e) {
            enabled = false;
            com.mojang.logging.LogUtils.getLogger().error("Сбой ИИ компаньона {}", mindName, e);
            say("У меня сбой. Подробности в логе; включить снова: /lm enable on");
        }
    }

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
    public void remove(net.minecraft.world.entity.RemovalReason reason) {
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
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (slot.getType() == EquipmentSlot.Type.ARMOR && !getItemBySlot(slot).isEmpty())
                    spawnAtLocation(getItemBySlot(slot).copy());
                setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
            }
            Containers.dropContents(level(), blockPosition(), inventory);
            inventory.clearContent();
            saveMind();
            say("Я погиб. Позови меня снова: /lm spawn " + mindName + " — я всё буду помнить.");
        }
        super.die(source);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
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
        saveMind();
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
