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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import ru.livingmind.brain.ReplyQueue;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraft.tags.BlockTags;
import ru.livingmind.brain.Config;
import ru.livingmind.brain.Llm;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Чат, команды и враждебность мобов к компаньону. */
@Mod.EventBusSubscriber(modid = LivingMindMod.ID)
public final class Events {
    private static List<CompanionEntity> companions(ServerLevel level) {
        return new ArrayList<>(level.getEntities(LivingMindMod.COMPANION.get(), e -> e.isAlive()));
    }

    private record Heard(UUID player, String text) {}
    private static final ReplyQueue<Heard> HEARD = new ReplyQueue<>();

    /**
     * Событие чата приходит ДО того, как сообщение игрока показано всем. Поэтому здесь его только
     * откладываем, а обрабатываем через полсекунды из тика сервера.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void chat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        HEARD.add(new Heard(player.getUUID(), event.getRawText()), player.server.getTickCount(), 10);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || HEARD.isEmpty()) return;
        for (Heard heard : HEARD.take(event.getServer().getTickCount())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(heard.player());
            if (player == null) continue;
            String text = heard.text();
            for (ServerLevel level : event.getServer().getAllLevels())
                for (CompanionEntity c : companions(level)) {
                    boolean named = text.toLowerCase(Locale.ROOT).contains(c.mindName.toLowerCase(Locale.ROOT));
                    boolean near = c.level() == player.level() && c.distanceTo(player) <= 16;
                    boolean mine = c.ownerId == null || c.ownerId.equals(player.getUUID());
                    if (c.enabled && mine && (Settings.get().answerEverything || named || near)) c.hear(player, text);
                }
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { HEARD.clear(); }

    private static void react(ServerPlayer player, String key) {
        for (ServerLevel level : player.server.getAllLevels())
            for (CompanionEntity c : companions(level))
                if (player.getUUID().equals(c.ownerId)) c.react(key, player.getGameProfile().getName());
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) react(player, "player_death");
    }

    @SubscribeEvent
    public static void advancement(AdvancementEvent.AdvancementEarnEvent event) {
        var display = event.getAdvancement().getDisplay();
        if (event.getEntity() instanceof ServerPlayer player && display != null && display.shouldAnnounceChat())
            react(player, "player_advancement");
    }

    @SubscribeEvent
    public static void mined(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && event.getState().is(BlockTags.DIAMOND_ORES))
            react(player, "player_diamond");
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
                {"explore", "исследуй"}, {"build", "построй дом"}, {"free", "свободен"}, {"myhome", "это мой дом"},
                {"guard", "охраняй меня"}, {"wood", "добудь дерева"}, {"stone", "добудь камня"}, {"iron", "добудь железо"},
                {"farm", "сделай ферму"}, {"cook", "приготовь еду"}, {"food", "дай мне еды"}, {"dance", "потанцуй"},
                {"plans", "какие планы"}, {"help", "что ты умеешь"}};
        for (String[] p : phrases)
            root.then(Commands.literal(p[0]).executes(c -> with(c, (player, e) -> e.hear(player, p[1]))));
        root.then(Commands.literal("ai").executes(c -> ai(c, null, ""))
                .then(Commands.argument("kind", StringArgumentType.word())
                        .executes(c -> ai(c, StringArgumentType.getString(c, "kind"), ""))
                        .then(Commands.argument("model", StringArgumentType.greedyString())
                                .executes(c -> ai(c, StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "model"))))));
        root.then(Commands.literal("chatter").then(Commands.argument("level", StringArgumentType.word()).executes(c -> {
            String level = StringArgumentType.getString(c, "level");
            if (!List.of("quiet", "normal", "talkative").contains(level)) {
                c.getSource().sendFailure(Component.literal("quiet, normal или talkative"));
                return 0;
            }
            Settings.get().chatter = level;
            Settings.save();
            c.getSource().sendSuccess(() -> Component.literal("Общительность: " + level), false);
            return 1;
        })));
        root.then(Commands.literal("find").executes(c -> {
            ServerPlayer player = c.getSource().getPlayerOrException();
            for (ServerLevel level : player.server.getAllLevels())
                for (CompanionEntity e : companions(level))
                    player.sendSystemMessage(Component.literal(e.mindName + ": " + e.blockPosition().toShortString()
                            + " (" + level.dimension().location().getPath() + ")"));
            return 1;
        }));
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

    /** /lm ai — проверить связь; /lm ai ollama|anthropic|openai|off [модель] — переключить. */
    private static int ai(CommandContext<CommandSourceStack> c, String kind, String model) {
        CommandSourceStack source = c.getSource();
        if (!source.getServer().isSingleplayer() && !source.hasPermission(2)) {
            source.sendFailure(Component.literal("Менять настройки ИИ может только администратор"));
            return 0;
        }
        Settings.reload();
        Config config = Settings.get();
        if (kind != null) {
            if (!List.of("off", "ollama", "anthropic", "openai").contains(kind)) {
                source.sendFailure(Component.literal("off, ollama, anthropic или openai"));
                return 0;
            }
            config.ai = kind;
            config.model = model.trim();
            Settings.save();
        }
        if (!config.aiOn()) {
            source.sendSuccess(() -> Component.literal("Модель выключена: отвечаю своими репликами."), false);
            return 1;
        }
        source.sendSuccess(() -> Component.literal("Проверяю связь с " + config.ai + "..."), false);
        var server = source.getServer();
        Settings.AI.execute(() -> {
            String result;
            try {
                result = "Связь есть. Ответ модели: " + Llm.ask(config, "Ответь одним коротким предложением по-русски.", "Привет!");
            } catch (IOException | RuntimeException e) {
                result = "Связи нет: " + e.getMessage();
            }
            String text = result;
            server.execute(() -> source.sendSuccess(() -> Component.literal(text), false));
        });
        return 1;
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
