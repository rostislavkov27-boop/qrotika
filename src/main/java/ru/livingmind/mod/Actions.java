package ru.livingmind.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.CropBlock;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import ru.livingmind.brain.Blueprint;
import ru.livingmind.brain.Goal;
import ru.livingmind.brain.Mind;
import ru.livingmind.brain.Planner;
import ru.livingmind.brain.Words;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Исполнитель: превращает выбранное занятие в проверяемые действия.
 * Задача возвращает null (ещё идёт), "" (успех) или причину неудачи.
 */
final class Actions {
    private interface Task { String tick(); }
    private static final String PAUSE = "~"; // сейчас делать нечего: это не ошибка

    private final CompanionEntity me;
    private final Map<BlockPos, Long> blacklist = new HashMap<>(); // куда не удалось добраться
    private Goal goal = Goal.IDLE;
    private Task task;
    private int age, pause;
    private BlockPos cracking;

    Actions(CompanionEntity me) { this.me = me; }

    private ServerLevel level() { return (ServerLevel) me.level(); }
    private Mind mind() { return me.mind(); }
    private long now() { return level().getGameTime(); }

    void set(Goal next) {
        if (next == goal) return;
        goal = next;
        stop();
        pause = urgent() ? 0 : 6 + me.getRandom().nextInt(10); // короткая заминка перед новым делом
    }

    private boolean urgent() {
        return goal == Goal.FLEE || goal == Goal.FIGHT || goal == Goal.FOLLOW || goal == Goal.GUARD || goal == Goal.COME;
    }

    /** Остановиться, не забывая, чем занимался (например, пока игрок смотрит меню). */
    void halt() { stop(); }

    private void stop() {
        task = null;
        age = 0;
        me.walker.stop();
        if (me.isUsingItem()) me.stopUsingItem();
        if (cracking != null) level().destroyBlockProgress(me.getId(), cracking, -1);
        cracking = null;
    }

    void tick() {
        if (task == null) {
            if (pause > 0) { pause--; return; }
            task = create();
            age = 0;
            if (task == null) { pause = 20; return; }
        }
        String result = task.tick();
        boolean endless = goal == Goal.GUARD || goal == Goal.FOLLOW || goal == Goal.STAY || goal == Goal.REST || goal == Goal.IDLE;
        if (result == null && !endless && ++age > 2400) result = "это заняло слишком много времени";
        if (result == null) return;
        if (result.equals(PAUSE)) {
            mind().experience.pause(goal.name(), now() + 2400);
            if (mind().order == goal) mind().order = null;
            stop();
            return;
        }
        if (!endless) mind().result(goal, result.isEmpty(), result, now());
        stop();
        if (!urgent()) pause = result.isEmpty() ? 5 + me.getRandom().nextInt(12) : 30;
    }

    private Task create() {
        return switch (goal) {
            case FLEE -> this::flee;
            case FIGHT -> new Fight();
            case EAT -> new Eat();
            case FIND_FOOD -> new Hunt();
            case FOLLOW -> new Follow();
            case STAY, REST -> this::rest;
            case IDLE -> this::stroll;
            case EXPLORE -> new Explore();
            case COME, VISIT_PLAYER -> new Visit();
            case RETURN_HOME -> goTo(Sense.pos(mind().memory.fact("home")), "я не знаю, где дом");
            case STORE_ITEMS -> new Store();
            case GET_TOOLS, STOCK_WOOD, STOCK_STONE, BUILD_HOUSE, IRON_AGE, COOK, FARM -> fromPlan();
            case GUARD -> new Guard();
            case GIVE -> new Give();
        };
    }

    private Task fromPlan() {
        List<Planner.Step> plan = mind().plan(goal, Sense.look(me));
        if (plan.isEmpty()) return goal == Goal.BUILD_HOUSE ? new Build() : goal == Goal.FARM ? new Farm() : null;
        Planner.Step step = plan.get(0);
        if (step.kind() == Planner.Kind.CRAFT) return new Craft(step);
        if (step.kind() == Planner.Kind.SMELT) return new Smelt(step);
        return switch (step.item()) {
            case "log" -> new Mine(this::naturalLog, 20, 3, 8, "не нашёл деревьев");
            case "coal" -> new Mine(p -> level().getBlockState(p).is(BlockTags.COAL_ORES) && exposed(p), 16, 8, 6, "не нашёл угля");
            case "cobble" -> underground("stone", p -> level().getBlockState(p).is(Blocks.STONE) && exposed(p), "на поверхности нет камня");
            case "raw_iron" -> underground("iron", p -> level().getBlockState(p).is(BlockTags.IRON_ORES) && exposed(p), "не вижу железной руды");
            default -> () -> "я не умею добывать " + step.item();
        };
    }

    /** Два способа добычи из недр; какой лучше, решает накопленный опыт. */
    private Task underground(String what, Predicate<BlockPos> visible, String missing) {
        if (nearest(visible, 6, 4, 4) != null) return new Mine(visible, 6, 4, 4, missing);
        String method = mind().experience.best(what + ":surface", what + ":dig", now());
        Task inner = method.endsWith(":surface") ? new Mine(visible, 16, 6, 6, missing) : new Dig();
        return () -> {
            String r = inner.tick();
            if (r != null) mind().experience.record(method, r.isEmpty(), r, now());
            return r;
        };
    }

    // ---------- Движение ----------

    /** Подход к точке с обнаружением застревания. */
    private final class Mover {
        private double best = Double.MAX_VALUE;
        private int stale;

        String go(Vec3 target, double reach, double speed) {
            double d = me.getEyePosition().distanceTo(target);
            if (d <= reach) {
                me.walker.stop();
                return "";
            }
            if (d < best - 0.5) { best = d; stale = 0; }
            else if (++stale > 160) return "не могу туда пройти";
            me.walker.go(target, speed > 1.2);
            return null;
        }
    }

    private Task goTo(BlockPos target, String unknown) {
        if (target == null) return () -> unknown;
        Mover mover = new Mover();
        return () -> mover.go(Vec3.atBottomCenterOf(target), 2.2, 1.0);
    }

    private String stroll() {
        // Без дела: редкие короткие прогулки с долгими остановками
        if (me.walker.idle() && me.getRandom().nextInt(260) == 0) {
            Vec3 v = LandRandomPos.getPos(me, 7, 3);
            if (v != null) me.walker.go(v, false);
        }
        return null;
    }

    private String rest() {
        me.walker.stop();
        ServerPlayer p = me.owner();
        if (p != null && me.distanceTo(p) < 6) me.gaze.at(p, Gaze.NOTICE, 10);
        return null;
    }

    private class Follow implements Task {
        private boolean moving, running;

        public String tick() {
            ServerPlayer p = me.owner();
            if (p == null) { me.walker.stop(); return null; }
            double d = me.distanceTo(p);
            // Разные пороги «начать» и «перестать», чтобы не топтаться на границе
            if (d > 4.5) moving = true;
            else if (d < 2.8) moving = false;
            if (d > 9 || (p.isSprinting() && d > 6)) running = true;
            else if (d < 5) running = false;
            if (moving) me.walker.go(p.position(), running);
            else {
                me.walker.stop();
                me.gaze.at(p, Gaze.NOTICE, 10);
            }
            return null;
        }
    }

    private class Visit implements Task {
        private final Mover mover = new Mover();
        public String tick() {
            ServerPlayer p = me.owner();
            if (p == null) return "тебя нет рядом в этом измерении";
            String r = mover.go(p.getEyePosition(), 3.0, 1.1);
            if ("".equals(r)) {
                me.say(goal == Goal.COME ? "Я здесь." : "Решил тебя навестить. Как ты?");
                if (goal == Goal.COME) mind().order = null;
                mind().needs.social = 0;
            }
            return r;
        }
    }

    /** Разведка держит выбранное направление и останавливается осмотреться, а не мечется. */
    private class Explore implements Task {
        private Mover mover = new Mover();
        private final double heading = me.getRandom().nextDouble() * Math.PI * 2;
        private Vec3 target;
        private int legs, looking;

        public String tick() {
            if (looking > 0) {
                if (looking % 30 == 0) {
                    double a = heading + (me.getRandom().nextDouble() - 0.5) * 3;
                    me.gaze.at(me.getEyePosition().add(Math.cos(a) * 8, -0.5, Math.sin(a) * 8), Gaze.NOTICE, 28);
                }
                return --looking == 0 && legs >= 4 ? "" : null;
            }
            if (target == null) {
                Vec3 ahead = me.position().add(Math.cos(heading) * 40, 0, Math.sin(heading) * 40);
                target = DefaultRandomPos.getPosTowards(me, 20, 7, ahead, Math.PI / 3);
                if (target == null) target = LandRandomPos.getPos(me, 16, 7);
                if (target == null) return "некуда идти";
                mover = new Mover();
                return null;
            }
            String r = mover.go(target, 3.0, 1.0);
            if (r == null) return null;
            if (!r.isEmpty()) return legs > 0 ? "" : r;
            notice();
            target = null;
            legs++;
            looking = 60 + me.getRandom().nextInt(50);
            return null;
        }

        private void notice() {
            BlockPos here = me.blockPosition();
            String biome = Sense.look(me).biome;
            if (mind().memory.fact("biome " + biome) == null) {
                mind().memory.learn("biome " + biome, Sense.text(here));
                mind().memory.remember(now(), "discovery", "Открыл биом " + biome, 6);
            }
            if (level().isVillage(here) && mind().memory.fact("village") == null) {
                mind().memory.learn("village", Sense.text(here));
                mind().memory.remember(now(), "discovery", "Нашёл деревню: " + Sense.text(here), 8);
                me.say("Я нашёл деревню: " + Sense.text(here) + "!");
            }
        }
    }

    // ---------- Бой и еда ----------

    private String flee() {
        List<Monster> threats = Sense.threats(me);
        if (threats.isEmpty()) return "";
        if (me.walker.idle()) {
            Vec3 away = DefaultRandomPos.getPosAway(me, 16, 7, threats.get(0).position());
            if (away != null) me.walker.go(away, true);
        }
        return null;
    }

    private void equip(ItemStack stack) {
        if (!ItemStack.isSameItem(me.getMainHandItem(), stack))
            me.setItemSlot(EquipmentSlot.MAINHAND, stack.copyWithCount(stack.isEmpty() ? 0 : 1));
    }

    private void attack(net.minecraft.world.entity.LivingEntity target) {
        ItemStack sword = me.body.find("iron_sword");
        if (sword.isEmpty()) sword = me.body.find("stone_sword");
        equip(sword);
        me.gaze.at(target, Gaze.WORK, 5);
        double d = me.distanceTo(target);
        if (d > 2.3) me.walker.go(target.position(), d > 4);
        else me.walker.stop();
        if (d <= 2.8 && me.tickCount % 13 == 0) {
            me.swing(InteractionHand.MAIN_HAND);
            if (me.doHurtTarget(target) && !sword.isEmpty()) sword.hurtAndBreak(1, me, e -> { });
        }
    }

    private class Fight implements Task {
        private Monster target;
        public String tick() {
            if (target != null && target.isDeadOrDying()) {
                mind().memory.remember(now(), "battle", "Победил: " + target.getName().getString(), 5);
                return "";
            }
            List<Monster> threats = Sense.threats(me);
            if (threats.isEmpty()) return "";
            target = threats.get(0);
            attack(target);
            return null;
        }
    }

    private class Eat implements Task {
        private int ticks;
        public String tick() {
            ItemStack food = me.body.find("cooked_meat");
            if (food.isEmpty()) food = me.body.find("bread");
            if (food.isEmpty()) food = me.body.find("food");
            if (food.isEmpty()) return "еда кончилась";
            me.walker.stop();
            if (ticks == 0) {
                equip(food);
                me.startUsingItem(InteractionHand.MAIN_HAND);
            }
            if (++ticks < 30) return null; // останавливаем до конца, чтобы предмет не списался дважды
            me.stopUsingItem();
            FoodProperties props = food.getFoodProperties(me);
            me.hunger = Math.min(20, me.hunger + (props == null ? 2 : props.getNutrition()));
            food.shrink(1);
            equip(ItemStack.EMPTY);
            return "";
        }
    }

    /** Охота, не уничтожая стадо и не трогая чужих животных. */
    private class Hunt implements Task {
        private Animal prey;
        private int linger;
        public String tick() {
            if (prey == null) {
                List<Animal> all = level().getEntitiesOfClass(Animal.class, me.getBoundingBox().inflate(24, 8, 24),
                        a -> (a instanceof Cow || a instanceof Pig || a instanceof Sheep || a instanceof Rabbit)
                                && !a.isBaby() && !a.hasCustomName() && !a.isLeashed() && !nearPlayerHome(a.blockPosition()));
                prey = all.stream().filter(a -> all.stream().filter(b -> b.getType() == a.getType()).count() >= 3)
                        .min(java.util.Comparator.comparingDouble(me::distanceToSqr)).orElse(null);
                return prey == null ? "рядом нет подходящей добычи" : null;
            }
            if (prey.isDeadOrDying()) {
                me.walker.go(prey.position(), false);
                return ++linger > 60 ? "" : null;
            }
            attack(prey);
            return null;
        }
    }

    private boolean nearPlayerHome(BlockPos p) {
        BlockPos home = Sense.pos(mind().memory.fact("playerHome"));
        return home != null && home.distSqr(p) < 24 * 24;
    }

    // ---------- Добыча ----------

    private boolean exposed(BlockPos p) {
        for (Direction d : Direction.values())
            if (level().getBlockState(p.relative(d)).isAir()) return true;
        return false;
    }

    /** Бревно считается частью дерева, только если над ним растут настоящие листья: постройки не трогаем. */
    private boolean naturalLog(BlockPos p) {
        if (!level().getBlockState(p).is(BlockTags.LOGS)) return false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, 0, -2), p.offset(2, 7, 2))) {
            BlockState s = level().getBlockState(q);
            if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) return true;
        }
        return false;
    }

    private BlockPos nearest(Predicate<BlockPos> wanted, int r, int down, int up) {
        BlockPos c = me.blockPosition(), best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -down, -r), c.offset(r, up, r))) {
            double d = p.distSqr(c);
            if (d >= bestDistance || !level().hasChunkAt(p) || level().getBlockState(p).isAir()) continue;
            if (blacklist.getOrDefault(p, 0L) > now() || !wanted.test(p)) continue;
            best = p.immutable();
            bestDistance = d;
        }
        return best;
    }

    /** Ломает блок постепенно, лучшим инструментом. null = ещё ломаю. */
    private final class Breaker {
        private int progress, aim;
        private BlockPos aimed;

        String hit(BlockPos pos) {
            BlockState state = level().getBlockState(pos);
            if (state.isAir()) return "";
            if (!ForgeEventFactory.getMobGriefingEvent(level(), me)) return "правило mobGriefing запрещает мне ломать блоки";
            float hardness = state.getDestroySpeed(level(), pos);
            if (hardness < 0) return "этот блок нельзя сломать";
            ItemStack tool = me.body.find("iron_pickaxe");
            if (tool.isEmpty()) tool = me.body.find("stone_pickaxe");
            if (tool.isEmpty()) tool = me.body.find("wood_pickaxe");
            if (!state.is(BlockTags.MINEABLE_WITH_PICKAXE)) tool = ItemStack.EMPTY;
            boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
            if (!correct) return "нужна кирка";
            float speed = tool.isEmpty() ? 1f : tool.getDestroySpeed(state);
            int needed = Math.max(1, (int) Math.ceil(hardness * 30 / speed));
            equip(tool);
            me.walker.stop();
            me.gaze.at(Vec3.atCenterOf(pos), Gaze.WORK, 5);
            if (!pos.equals(aimed)) { aimed = pos.immutable(); aim = 7; }
            if (aim > 0) { aim--; return null; }
            me.swing(InteractionHand.MAIN_HAND); // игра сама повторяет взмах с правильным ритмом
            cracking = pos;
            level().destroyBlockProgress(me.getId(), pos, Math.min(9, progress * 10 / needed));
            if (++progress < needed) return null;
            List<ItemStack> drops = Block.getDrops(state, level(), pos, level().getBlockEntity(pos), me, tool);
            level().destroyBlock(pos, false, me);
            level().destroyBlockProgress(me.getId(), pos, -1);
            drops.forEach(me.body::give);
            if (!tool.isEmpty()) tool.hurtAndBreak(1, me, e -> { });
            cracking = null;
            progress = 0;
            return "";
        }
    }

    private class Mine implements Task {
        private final Predicate<BlockPos> wanted;
        private final int radius, down, up;
        private final String missing;
        private final Breaker breaker = new Breaker();
        private Mover mover = new Mover();
        private BlockPos target;
        private Vec3 wander;
        private int wanders, unreachable;

        Mine(Predicate<BlockPos> wanted, int radius, int down, int up, String missing) {
            this.wanted = wanted;
            this.radius = radius;
            this.down = down;
            this.up = up;
            this.missing = missing;
        }

        public String tick() {
            if (wander != null) {
                if (mover.go(wander, 3.0, 1.0) != null) { wander = null; mover = new Mover(); }
                return null;
            }
            if (target == null) {
                target = nearest(wanted, radius, down, up);
                if (target != null) return null;
                if (++wanders > 3) return missing;
                wander = LandRandomPos.getPos(me, 24, 6);
                mover = new Mover();
                return null;
            }
            if (!wanted.test(target)) { target = null; return null; }
            String moved = mover.go(Vec3.atCenterOf(target), 4.5, 1.0);
            if (moved == null) return null;
            if (!moved.isEmpty()) {
                blacklist.put(target, now() + 6000);
                target = null;
                mover = new Mover();
                return ++unreachable > 3 ? moved : null;
            }
            return breaker.hit(target);
        }
    }

    /** Ступенчатая шахта: по ней всегда можно подняться обратно. */
    private class Dig implements Task {
        private final Direction dir = me.getDirection();
        private BlockPos front;
        private Vec3 away;
        private final Breaker breaker = new Breaker();
        private Mover mover = new Mover();

        public String tick() {
            if (front == null) {
                BlockPos home = Sense.pos(mind().memory.fact("home"));
                if (home != null && home.distSqr(me.blockPosition()) < 144) {
                    if (away == null) away = DefaultRandomPos.getPosAway(me, 20, 6, Vec3.atCenterOf(home));
                    if (away == null) return "не могу отойти от дома";
                    String r = mover.go(away, 3.0, 1.0);
                    if (r != null) { away = null; mover = new Mover(); }
                    return null;
                }
                front = me.blockPosition().relative(dir);
            }
            BlockPos floor = front.below(2);
            if (me.getY() < level().getSeaLevel() - 20) return "слишком глубоко";
            if (!level().getBlockState(floor).isSolid()) return "впереди пустота";
            for (BlockPos p : new BlockPos[]{front.above(), front, front.below()}) {
                BlockState s = level().getBlockState(p);
                for (Direction d : Direction.values())
                    if (!level().getFluidState(p.relative(d)).isEmpty()) return "впереди вода или лава";
                if (s.isAir()) continue;
                if (!(s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND)
                        || s.is(Blocks.GRAVEL) || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.canBeReplaced()))
                    return "на пути чужой или опасный блок";
                String r = breaker.hit(p);
                return r == null || r.isEmpty() ? null : r;
            }
            String moved = mover.go(Vec3.atBottomCenterOf(front.below()).add(0, 1.6, 0), 0.9, 0.8);
            if (moved != null && moved.isEmpty()) return "";
            return moved;
        }
    }

    // ---------- Крафт, строительство, склад ----------

    private boolean place(BlockPos pos, BlockState state) {
        if (!level().getBlockState(pos).canBeReplaced()) return false;
        if (state.blocksMotion() && new AABB(pos).intersects(me.getBoundingBox())) return false;
        me.gaze.at(Vec3.atCenterOf(pos), Gaze.WORK, 10);
        me.swing(InteractionHand.MAIN_HAND);
        return level().setBlock(pos, Block.updateFromNeighbourShapes(state, level(), pos), 3);
    }

    private class Craft implements Task {
        private final Planner.Step step;
        private final Mover mover = new Mover();
        private int wait;

        Craft(Planner.Step step) { this.step = step; }

        public String tick() {
            Planner.Recipe recipe = Planner.RECIPES.get(step.item());
            if (recipe.table()) {
                BlockPos table = Sense.table(me);
                if (table == null) return placeTable();
                String moved = mover.go(Vec3.atCenterOf(table), 4.0, 1.0);
                if (moved == null || !moved.isEmpty()) return moved;
            }
            if (++wait < 20) return null;
            for (var in : recipe.in().entrySet())
                if (me.body.count(in.getKey()) < in.getValue() * step.count()) return "не хватает материалов";
            for (int i = 0; i < step.count(); i++) {
                ItemStack out = output(recipe.yield());
                recipe.in().forEach(me.body::remove);
                me.body.give(out);
            }
            if (step.item().endsWith("pickaxe") || step.item().endsWith("sword") || step.item().startsWith("iron_"))
                mind().memory.remember(now(), "craft", "Сделал " + Words.item(step.item()), 5);
            return "";
        }

        private ItemStack output(int n) {
            Item planks = me.body.find("planks").getItem();
            Item item = switch (step.item()) {
                case "planks" -> Body.variant(me.body.find("log").getItem(), "_log", "_planks");
                case "door" -> Body.variant(planks, "_planks", "_door");
                case "fence" -> Body.variant(planks, "_planks", "_fence");
                default -> {
                    String path = switch (step.item()) {
                        case "table" -> "crafting_table";
                        case "wood_pickaxe" -> "wooden_pickaxe";
                        case "hoe" -> "wooden_hoe";
                        default -> step.item();
                    };
                    yield ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", path));
                }
            };
            return new ItemStack(item, n);
        }

        private String placeTable() {
            return placeStation("table", Blocks.CRAFTING_TABLE, "верстак");
        }
    }

    private String placeStation(String id, Block block, String name) {
        if (me.body.find(id).isEmpty()) return "нужен " + name;
        BlockPos c = me.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, -1, -2), c.offset(2, 1, 2)))
            if (level().getBlockState(p.below()).isSolid() && place(p.immutable(), block.defaultBlockState())) {
                me.body.remove(id, 1);
                return null;
            }
        return "некуда поставить " + name;
    }

    /** Переплавка и готовка у настоящей печи; сама плавка ускоренная (5 секунд на предмет). */
    private class Smelt implements Task {
        private final Planner.Step step;
        private final Mover mover = new Mover();
        private int wait;

        Smelt(Planner.Step step) { this.step = step; }

        public String tick() {
            BlockPos furnace = Sense.furnace(me);
            if (furnace == null) return placeStation("furnace", Blocks.FURNACE, "печь");
            String moved = mover.go(Vec3.atCenterOf(furnace), 4.0, 1.0);
            if (moved == null || !moved.isEmpty()) return moved;
            equip(ItemStack.EMPTY);
            me.gaze.at(Vec3.atCenterOf(furnace), Gaze.WORK, 5);
            if (++wait < step.count() * 100) return null;
            String input = Planner.RECIPES.get(step.item()).in().keySet().iterator().next();
            int n = step.count();
            if (me.body.count(input) < n) return "не хватает сырья для печи";
            if (me.body.count("coal") >= Planner.coalFor(n)) me.body.remove("coal", Planner.coalFor(n));
            else if (me.body.count("planks") >= Planner.planksFor(n)) me.body.remove("planks", Planner.planksFor(n));
            else return "нет топлива";
            for (int i = 0; i < n; i++) {
                ItemStack raw = me.body.find(input);
                Item result = input.equals("raw_iron") ? Items.IRON_INGOT : cooked(raw.getItem());
                raw.shrink(1);
                me.body.give(new ItemStack(result));
            }
            return "";
        }

        private Item cooked(Item raw) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(raw);
            return ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", "cooked_" + key.getPath()));
        }
    }

    /** Ферма у воды возле дома: один шаг за раз (собрать, посадить, вспахать, найти семена). */
    private class Farm implements Task {
        private final Mover mover = new Mover();
        private BlockPos target;

        public String tick() {
            BlockPos home = Sense.pos(mind().memory.fact("home"));
            if (home == null) return PAUSE;
            BlockPos water = Sense.pos(mind().memory.fact("farm"));
            if (water == null) {
                if (me.blockPosition().distSqr(home) > 64) {
                    String r = mover.go(Vec3.atBottomCenterOf(home), 4.0, 1.0);
                    return r == null || r.isEmpty() ? null : r;
                }
                water = nearest(p -> level().getBlockState(p).is(Blocks.WATER) && level().getFluidState(p).isSource()
                        && tillable(p.north(), home) | tillable(p.south(), home) | tillable(p.east(), home) | tillable(p.west(), home), 24, 6, 3);
                if (water == null) {
                    if (mind().memory.fact("вода для фермы") == null) {
                        me.say("Для фермы нужна вода рядом с домом, а я её не вижу.");
                        mind().memory.learn("вода для фермы", "пока не нашёл");
                    }
                    return PAUSE;
                }
                mind().memory.learn("farm", Sense.text(water));
                mind().memory.remember(now(), "farm", "Выбрал место для фермы: " + Sense.text(water), 7);
            }
            if (target == null) target = choose(water, home);
            if (target == null) return PAUSE;
            String moved = mover.go(Vec3.atCenterOf(target), 4.0, 0.9);
            if (moved == null || !moved.isEmpty()) return moved;
            return work(target);
        }

        private boolean tillable(BlockPos p, BlockPos home) {
            BlockState above = level().getBlockState(p.above());
            return level().getBlockState(p).is(BlockTags.DIRT) && (above.isAir() || above.is(Blocks.GRASS))
                    && home.distSqr(p) > 36; // пол дома не перекапываем
        }

        private BlockPos choose(BlockPos water, BlockPos home) {
            BlockPos empty = null, soil = null;
            boolean seeds = me.body.count("seeds") > 0, hoe = me.body.count("hoe") > 0;
            for (BlockPos p : BlockPos.betweenClosed(water.offset(-3, 0, -3), water.offset(3, 0, 3))) {
                BlockState above = level().getBlockState(p.above());
                if (above.getBlock() instanceof CropBlock crop && crop.isMaxAge(above)) return p.above().immutable();
                if (seeds && empty == null && level().getBlockState(p).is(Blocks.FARMLAND) && above.isAir()) empty = p.immutable();
                if (hoe && seeds && soil == null && tillable(p, home)) soil = p.immutable();
            }
            if (empty != null) return empty;
            if (soil != null) return soil;
            return seeds ? null : nearest(p -> level().getBlockState(p).is(Blocks.GRASS), 16, 3, 3);
        }

        private String work(BlockPos p) {
            if (!ForgeEventFactory.getMobGriefingEvent(level(), me)) return "правило mobGriefing запрещает мне менять блоки";
            BlockState state = level().getBlockState(p);
            me.swing(InteractionHand.MAIN_HAND);
            if (state.getBlock() instanceof CropBlock || state.is(Blocks.GRASS)) {
                List<ItemStack> drops = Block.getDrops(state, level(), p, null, me, ItemStack.EMPTY);
                level().destroyBlock(p, false, me);
                drops.forEach(me.body::give);
                if (state.getBlock() instanceof CropBlock && me.body.count("seeds") > 0) {
                    level().setBlock(p, Blocks.WHEAT.defaultBlockState(), 3);
                    me.body.remove("seeds", 1);
                }
            } else if (state.is(Blocks.FARMLAND)) {
                level().setBlock(p.above(), Blocks.WHEAT.defaultBlockState(), 3);
                me.body.remove("seeds", 1);
            } else {
                if (level().getBlockState(p.above()).is(Blocks.GRASS)) level().destroyBlock(p.above(), false, me);
                level().setBlock(p, Blocks.FARMLAND.defaultBlockState(), 3);
                me.body.find("hoe").hurtAndBreak(1, me, e -> { });
            }
            return "";
        }
    }

    /** Идёт за хозяином и бьёт тех, кто к нему подобрался. */
    private class Guard implements Task {
        private final Follow follow = new Follow();
        public String tick() {
            ServerPlayer owner = me.owner();
            if (owner != null && me.getHealth() > 6) {
                List<Monster> near = level().getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(10, 4, 10),
                        m -> m.isAlive() && !(m instanceof Creeper) && (m.getTarget() == owner || !(m instanceof NeutralMob)));
                if (!near.isEmpty()) {
                    attack(near.get(0));
                    return null;
                }
            }
            return follow.tick();
        }
    }

    private class Give implements Task {
        private final Mover mover = new Mover();
        public String tick() {
            ServerPlayer owner = me.owner();
            if (owner == null) return PAUSE;
            String moved = mover.go(owner.getEyePosition(), 3.5, 1.1);
            if (moved == null || !moved.isEmpty()) return moved;
            String what = mind().giveWhat;
            int total = me.body.count(what);
            int left = what.equals("food") || what.equals("bread") ? Math.min(8, (total + 1) / 2) : Math.min(64, total);
            while (left > 0) {
                ItemStack stack = me.body.find(what);
                if (stack.isEmpty()) break;
                ItemStack part = stack.split(Math.min(left, stack.getCount()));
                left -= part.getCount();
                owner.getInventory().add(part);
                if (!part.isEmpty()) owner.drop(part, false);
            }
            me.say("Держи!");
            mind().relationship.record("gift", 1);
            mind().order = null;
            return "";
        }
    }

    private BlockPos chooseSite(Blueprint b) {
        BlockPos anchor = Sense.pos(mind().memory.fact("buildAnchor"));
        int min = anchor == null ? 0 : 8; // не строить поверх дома игрока
        if (anchor == null) anchor = me.blockPosition();
        for (int r = min; r <= 32; r += 2)
            for (int dx = -r; dx <= r; dx += 2)
                for (int dz = -r; dz <= r; dz += 2) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = anchor.getX() + dx, z = anchor.getZ() + dz;
                    if (!level().hasChunkAt(new BlockPos(x, anchor.getY(), z))) continue;
                    BlockPos origin = new BlockPos(x, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    if (suitable(origin, b)) return origin;
                }
        return null;
    }

    private boolean suitable(BlockPos origin, Blueprint b) {
        for (int x = -1; x <= b.width; x++)
            for (int z = -1; z <= b.depth; z++) {
                BlockState ground = level().getBlockState(origin.offset(x, -1, z));
                if (!(ground.is(BlockTags.DIRT) || ground.is(BlockTags.SAND) || ground.is(BlockTags.BASE_STONE_OVERWORLD)))
                    return false;
                for (int y = 0; y < 4; y++) {
                    BlockState s = level().getBlockState(origin.offset(x, y, z));
                    if (!s.canBeReplaced() || !s.getFluidState().isEmpty()) return false;
                }
            }
        return true;
    }

    private class Build implements Task {
        private final Blueprint plan = mind().blueprint();
        private Mover mover = new Mover();
        private BlockPos site = Sense.pos(mind().memory.fact("site"));
        private boolean inside;

        public String tick() {
            if (site == null) {
                site = chooseSite(plan);
                if (site == null) return "не нашёл ровного свободного места";
                mind().memory.learn("site", Sense.text(site));
                mind().memory.remember(now(), "build", "Выбрал место для дома: " + Sense.text(site), 7);
                return null;
            }
            BlockPos center = site.offset(plan.width / 2, 0, plan.depth / 2);
            if (!inside) {
                String moved = mover.go(Vec3.atBottomCenterOf(center).add(0, 1.6, 0), 0.9, 1.0);
                if (moved == null) return null;
                if (!moved.isEmpty()) return moved;
                inside = true;
            }
            int beat = me.tickCount % 9;
            if (beat != 0 && beat != 6) return null;
            if (me.blockPosition().distSqr(center) > 2) { inside = false; mover = new Mover(); return null; }
            boolean waiting = false;
            for (Blueprint.Part part : plan.parts) {
                BlockPos pos = site.offset(part.x(), part.y(), part.z());
                if (!level().getBlockState(pos).canBeReplaced()) continue;
                String id = switch (part.role()) {
                    case WALL, ROOF -> "planks";
                    case WINDOW -> "fence";
                    case DOOR -> "door";
                    case TABLE -> "table";
                    case CHEST -> "chest";
                    case TORCH -> "torch";
                };
                boolean optional = part.role() == Blueprint.Role.TABLE || part.role() == Blueprint.Role.TORCH;
                ItemStack stack = me.body.find(id);
                if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) {
                    waiting |= !optional;
                    continue;
                }
                if (beat == 0) {
                    me.gaze.at(Vec3.atCenterOf(pos), Gaze.WORK, 9);
                    return null;
                }
                if (build(pos, item.getBlock(), part.role())) {
                    stack.shrink(1);
                    return null;
                }
                // Мешаю сам себе или кто-то зашёл на место: вернуться в центр и повторить (ограничено тайм-аутом)
                if (!optional) { inside = false; mover = new Mover(); return null; }
            }
            if (waiting) return ""; // материалы кончились: планировщик добудет ещё
            mind().memory.learn("home", Sense.text(center));
            BlockPos chest = site.offset(plan.width - 2, 0, plan.depth - 2);
            mind().memory.learn("chest", Sense.text(chest));
            mind().memory.remember(now(), "home", "Я построил свой дом!", 9);
            me.say("Мой дом готов! Заходи в гости: " + Sense.text(center));
            return "";
        }

        private boolean build(BlockPos pos, Block block, Blueprint.Role role) {
            if (role != Blueprint.Role.DOOR) return place(pos, block.defaultBlockState());
            BlockState door = block.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
            if (!level().getBlockState(pos.above()).canBeReplaced()) return false;
            level().setBlock(pos, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
            level().setBlock(pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
            return true;
        }
    }

    private class Store implements Task {
        private final Mover mover = new Mover();
        public String tick() {
            BlockPos pos = Sense.pos(mind().memory.fact("chest"));
            if (pos == null) return "у меня нет сундука";
            String moved = mover.go(Vec3.atCenterOf(pos), 3.5, 1.0);
            if (moved == null || !moved.isEmpty()) return moved;
            if (!(level().getBlockEntity(pos) instanceof ChestBlockEntity chest)) {
                mind().memory.forget("chest");
                return "мой сундук пропал";
            }
            boolean stored = store(chest, "log", 24);
            stored |= store(chest, "cobble", 40);
            return stored ? "" : "сундук полон";
        }

        private boolean store(ChestBlockEntity chest, String id, int keep) {
            int extra = me.body.count(id) - keep;
            boolean moved = false;
            while (extra > 0) {
                ItemStack stack = me.body.find(id);
                int n = Math.min(extra, stack.getCount());
                ItemStack rest = HopperBlockEntity.addItem(null, chest, stack.copyWithCount(n), null);
                int put = n - rest.getCount();
                if (put == 0) break;
                stack.shrink(put);
                extra -= put;
                moved = true;
            }
            return moved;
        }
    }
}
