package ru.livingmind.mod;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** Чат, команды и враждебность мобов к компаньону. */
@Mod.EventBusSubscriber(modid = LivingMindMod.ID)
public final class Events {
    private static List<CompanionEntity> companions(ServerLevel level) {
        return new ArrayList<>(level.getEntities(LivingMindMod.COMPANION.get(), e -> e.isAlive()));
    }

    @SubscribeEvent
    public static void chat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String text = event.getRawText();
        // Отвечаем после того, как сообщение игрока появится в чате
        player.server.execute(() -> {
            for (CompanionEntity c : companions(player.serverLevel())) {
                boolean named = text.toLowerCase(Locale.ROOT).contains(c.mindName.toLowerCase(Locale.ROOT));
                boolean mine = c.ownerId == null || c.ownerId.equals(player.getUUID());
                if (!c.enabled || !mine || (!named && c.distanceTo(player) > 16)) continue;
                String reply = c.mind().hear(player.getGameProfile().getName(), text, named, Sense.look(c));
                if (reply != null) c.say(reply);
            }
        });
    }

    @SubscribeEvent
    public static void monsters(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Monster mob && !(mob instanceof NeutralMob))
            mob.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(mob, CompanionEntity.class, true));
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("lm");
        root.then(Commands.literal("spawn").executes(c -> spawn(c, "Искра"))
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(c -> spawn(c, StringArgumentType.getString(c, "name")))));
        // Команды идут через тот же разбор речи, что и чат: компаньон может отказаться и объяснить почему
        String[][] phrases = {{"come", "подойди ко мне"}, {"follow", "следуй за мной"}, {"stay", "жди здесь"},
                {"explore", "исследуй"}, {"build", "построй дом"}, {"free", "свободен"}, {"myhome", "это мой дом"}};
        for (String[] p : phrases)
            root.then(Commands.literal(p[0]).executes(c -> with(c, (player, e) ->
                    e.say(e.mind().hear(player.getGameProfile().getName(), p[1], true, Sense.look(e))))));
        root.then(Commands.literal("inv").executes(c -> with(c, (player, e) -> e.openInventory(player))));
        root.then(Commands.literal("mind").executes(c -> with(c, (player, e) ->
                Net.send(player, e.mind().report(Sense.look(e))))));
        root.then(Commands.literal("journal").executes(c -> with(c, (player, e) -> {
            List<String> all = e.mind().report(Sense.look(e));
            Net.send(player, all.subList(Math.max(0, all.indexOf("== Журнал ==")), all.size()));
        })));
        root.then(Commands.literal("auto").then(Commands.argument("on", BoolArgumentType.bool()).executes(c -> with(c, (player, e) -> {
            e.mind().autonomy = BoolArgumentType.getBool(c, "on");
            player.sendSystemMessage(Component.literal("Самостоятельная деятельность: " + (e.mind().autonomy ? "вкл" : "выкл")));
        }))));
        root.then(Commands.literal("enable").then(Commands.argument("on", BoolArgumentType.bool()).executes(c -> with(c, (player, e) -> {
            e.enabled = BoolArgumentType.getBool(c, "on");
            player.sendSystemMessage(Component.literal("ИИ: " + (e.enabled ? "вкл" : "выкл")));
        }))));
        event.getDispatcher().register(root);
    }

    private static int spawn(CommandContext<CommandSourceStack> c, String raw) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        String name = raw.trim();
        if (name.isEmpty() || name.length() > 24) {
            c.getSource().sendFailure(Component.literal("Имя: от 1 до 24 символов"));
            return 0;
        }
        for (ServerLevel level : player.server.getAllLevels())
            for (CompanionEntity e : companions(level))
                if (player.getUUID().equals(e.ownerId) || e.mindName.equalsIgnoreCase(name)) {
                    c.getSource().sendFailure(Component.literal("Компаньон уже есть: " + e.mindName + " в " + e.blockPosition().toShortString()));
                    return 0;
                }
        CompanionEntity e = LivingMindMod.COMPANION.get().create(player.serverLevel());
        if (e == null) return 0;
        e.mindName = name;
        e.ownerId = player.getUUID();
        e.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
        e.finalizeSpawn(player.serverLevel(), player.serverLevel().getCurrentDifficultyAt(e.blockPosition()),
                MobSpawnType.COMMAND, null, null);
        player.serverLevel().addFreshEntity(e);
        e.say("Привет! Я " + name + ". Осмотрюсь и решу, чем заняться.");
        return 1;
    }

    private static int with(CommandContext<CommandSourceStack> c, BiConsumer<ServerPlayer, CompanionEntity> action)
            throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        CompanionEntity best = null;
        for (CompanionEntity e : companions(player.serverLevel()))
            if ((player.getUUID().equals(e.ownerId) || player.hasPermissions(2))
                    && (best == null || e.distanceToSqr(player) < best.distanceToSqr(player))) best = e;
        if (best == null) {
            c.getSource().sendFailure(Component.literal("Компаньона в этом измерении нет. Позови: /lm spawn"));
            return 0;
        }
        action.accept(player, best);
        return 1;
    }
}
