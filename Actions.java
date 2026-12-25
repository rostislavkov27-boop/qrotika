package ru.livingmind.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.item.AxeItem;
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
import ru.livingmind.brain.PathFinder;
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
            case FIND_FOOD, HUNT -> new Hunt();
            case FOLLOW -> new Follow();
            case STAY, REST -> this::rest;
            case IDLE -> this::stroll;
            case EXPLORE -> new Explore();
            case COME, VISIT_PLAYER -> new Visit();
            case RETURN_HOME -> goTo(Sense.pos(mind().memory.fact("home")), "я не знаю, где дом");
            case STORE_ITEMS -> new Store();
            case GET_TOOLS, STOCK_WOOD, STOCK_STONE, BUILD_HOUSE, IRON_AGE, COOK, FARM, EQUIP -> fromPlan();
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

    /**
     * Подход к точке. Сначала обычная ходьба; если тело не двигается или долго не приближается,
     * строится маршрут с прыжками, копанием, столбом и мостиком.
     */
    private final class Mover {
        private double best = Double.MAX_VALUE;
        private int ticks, stale, still, routes;
        private Vec3 last = me.position();
        private Route route;

        String go(Vec3 target, double reach, double speed) {
            double d = me.getEyePosition().distanceTo(target);
            if (d <= reach) {
                route = null;
                me.walker.stop();
                return "";
            }
            if (route != null) {
                String r = route.tick();
                if (r == null) return null;
                route = null;
                still = stale = 0;
                if (!r.isEmpty()) return r;
                return null;
            }
            if (d < best - 0.5) { best = d; stale = 0; }
            else stale++;
            if (++ticks % 10 == 0) {
                still = me.position().distanceToSqr(last) < 0.25 ? still + 10 : 0;
                last = me.position();
            }
            if (still >= 30 || stale > 160) {
                if (++routes > 6) return "не могу туда пройти: все обходы перепробованы";
                me.walker.stop();
                route = new Route(BlockPos.containing(target), reach > 3 ? 2 : 1);
                still = stale = 0;
                return null;
            }
            me.walker.go(target, speed > 1.2);
            return null;
        }
    }

    /** Выполняет маршрут поиска пути по шагам. */
    private final class Route implements PathFinder.World {
        private final BlockPos goal;
        private final int reach;
        private final Breaker breaker = new Breaker();
        private List<PathFinder.Step> steps;
        private int index, stepTicks, replans;

        Route(BlockPos goal, int reach) {
            this.goal = goal;
            this.reach = reach;
            breaker.bareHands = true; // чтобы выбраться, камень можно сломать и без кирки
        }

        private BlockPos block(PathFinder.Pos p) { return new BlockPos(p.x(), p.y(), p.z()); }

        @Override
        public PathFinder.Cell cell(int x, int y, int z) {
            BlockPos p = new BlockPos(x, y, z);
            if (!level().hasChunkAt(p)) return PathFinder.Cell.PROTECTED;
            BlockState b = level().getBlockState(p);
            if (b.getFluidState().is(FluidTags.LAVA) || b.is(BlockTags.FIRE) || b.is(Blocks.MAGMA_BLOCK) || b.is(Blocks.CACTUS))
                return PathFinder.Cell.DANGER;
            if (b.is(BlockTags.CLIMBABLE)) return PathFinder.Cell.LADDER;
            if (b.is(BlockTags.WOODEN_DOORS)) return PathFinder.Cell.AIR;
            if (b.getCollisionShape(level(), p).isEmpty())
                return b.getFluidState().is(FluidTags.WATER) ? PathFinder.Cell.WATER : PathFinder.Cell.AIR;
            return natural(p, b) ? PathFinder.Cell.SOLID : PathFinder.Cell.PROTECTED;
        }

        /** Природное можно копать; всё, что похоже на постройку, не трогаем. */
        private boolean natural(BlockPos p, BlockState b) {
            if (b.hasBlockEntity()) return false;
            if (b.getBlock() instanceof LeavesBlock) return !b.getValue(LeavesBlock.PERSISTENT);
            return b.is(BlockTags.DIRT) || b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(BlockTags.SAND) || b.is(Blocks.GRAVEL)
                    || b.is(BlockTags.COAL_ORES) || b.is(BlockTags.IRON_ORES) || b.is(BlockTags.COPPER_ORES)
                    || b.is(Blocks.SANDSTONE) || b.is(Blocks.SNOW_BLOCK) || b.is(BlockTags.TERRACOTTA) || naturalLog(p);
        }

        @Override
        public double digTicks(int x, int y, int z) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState b = level().getBlockState(p);
            float hardness = b.getDestroySpeed(level(), p);
            if (hardness < 0 || !ForgeEventFactory.getMobGriefingEvent(level(), me)) return -1;
            ItemStack tool = me.body.bestTool(b);
            boolean correct = !b.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(b);
            return hardness * (correct ? 30 : 100) / (tool.isEmpty() ? 1f : Math.max(1f, tool.getDestroySpeed(b)));
        }

        private boolean solid(BlockPos p) { return !level().getBlockState(p).getCollisionShape(level(), p).isEmpty(); }

        private String plan() {
            BlockPos at = BlockPos.containing(me.getX(), me.getY() + 0.2, me.getZ());
            PathFinder.Result found = PathFinder.find(this, new PathFinder.Pos(at.getX(), at.getY(), at.getZ()),
                    new PathFinder.Pos(goal.getX(), goal.getY(), goal.getZ()), reach, me.body.count("scaffold"), 2500);
            steps = found.steps();
            index = 0;
            stepTicks = 0;
            if (!steps.isEmpty()) return null;
            if (found.complete()) return "";
            return me.body.count("scaffold") == 0 ? "нет прохода, и у меня нет блоков, чтобы подняться"
                    : "нет прохода: вокруг то, что я не имею права ломать";
        }

        /** null — ещё иду, "" — маршрут пройден, иначе причина неудачи. */
        String tick() {
            me.getNavigation().stop();
            if (steps == null) return plan();
            if (index >= steps.size()) return "";
            PathFinder.Step step = steps.get(index);
            for (PathFinder.Pos d : step.dig()) {
                BlockPos p = block(d);
                if (!solid(p) || level().getBlockState(p).is(BlockTags.WOODEN_DOORS)) continue;
                String r = breaker.hit(p);
                if (r != null && !r.isEmpty()) return r;
                return null;
            }
            BlockPos to = block(step.to());
            BlockState door = level().getBlockState(to);
            if (door.getBlock() instanceof DoorBlock opening && door.is(BlockTags.WOODEN_DOORS))
                opening.setOpen(me, level(), door, to, true);
            Vec3 c = Vec3.atBottomCenterOf(to);
            double flat = Math.hypot(c.x - me.getX(), c.z - me.getZ());
            if (step.move() == PathFinder.Move.BRIDGE && !solid(block(step.place()))) {
                if (!putScaffold(block(step.place()))) return "не получилось поставить блок";
                return null;
            }
            if (step.move() == PathFinder.Move.PILLAR) {
                BlockPos under = block(step.place());
                me.getMoveControl().setWantedPosition(c.x, me.getY(), c.z, 0.5);
                me.gaze.at(Vec3.atCenterOf(under), Gaze.WORK, 5);
                if (!solid(under)) {
                    if (me.getY() >= under.getY() + 1.0) {
                        if (!putScaffold(under)) return "не получилось поставить блок";
                    } else if (me.onGround()) me.getJumpControl().jump();
                } else if (me.onGround() && me.getY() >= under.getY() + 0.9) next();
            } else {
                me.getMoveControl().setWantedPosition(c.x, c.y, c.z, 1.0);
                if (me.onClimbable() && Math.abs(c.y - me.getY()) > 0.2) {
                    Vec3 v = me.getDeltaMovement();
                    me.setDeltaMovement(v.x, c.y > me.getY() ? 0.2 : -0.15, v.z);
                } else if (step.move() == PathFinder.Move.UP && me.onGround() && flat < 1.3 && c.y > me.getY() + 0.5) {
                    me.getJumpControl().jump();
                } else if (me.isInWater() && c.y >= me.getY()) me.getJumpControl().jump();
                if (flat < 0.35 && Math.abs(c.y - me.getY()) < 0.6) next();
            }
            if (++stepTicks > 80) {
                if (++replans > 3) return "застрял и не смог выбраться";
                steps = null; // мир не такой, как ожидалось: прокладываем заново
            }
            return null;
        }

        private void next() {
            index++;
            stepTicks = 0;
        }

        private boolean putScaffold(BlockPos p) {
            ItemStack stack = me.body.find("scaffold");
            if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return false;
            if (!level().getBlockState(p).canBeReplaced()) return false;
            me.swing(InteractionHand.MAIN_HAND);
            level().setBlock(p, item.getBlock().defaultBlockState(), 3);
            stack.shrink(1);
            return true;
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
        private Mover mover;
        private int wait;

        public String tick() {
            ServerPlayer p = me.owner();
            if (p == null) { me.walker.stop(); return null; }
            double d = me.distanceTo(p);
            // Разные пороги «начать» и «перестать», чтобы не топтаться на границе
            if (d > 4.5 || Math.abs(p.getY() - me.getY()) > 3) moving = true;
            else if (d < 2.8) moving = false;
            if (d > 9 || (p.isSprinting() && d > 6)) running = true;
            else if (d < 5) running = false;
            if (wait > 0) wait--;
            if (moving && wait == 0) {
                if (mover == null) mover = new Mover();
                String r = mover.go(p.getEyePosition(), 2.8, running ? 1.35 : 1.0);
                if (r != null) {
                    mover = null;
                    if (!r.isEmpty()) {
                        me.say("Не могу до тебя добраться: " + r + ".");
                        wait = 400;
                    }
                }
            } else {
                mover = null;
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
                if (goal == Goal.COME) {
                    if (mind().job() != null) mind().finishJob(Sense.look(me), true, "");
                    else mind().order = null;
                }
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

    private long lastHit;
    private int retreat;

    private void shield(boolean up) {
        if (!me.getOffhandItem().is(Items.SHIELD)) return;
        if (up && !me.isUsingItem()) me.startUsingItem(InteractionHand.OFF_HAND);
        else if (!up && me.isUsingItem()) me.stopUsingItem();
    }

    /** Подойти, ударить с нужным ритмом, между ударами прикрыться щитом; от шипящего крипера отскочить. */
    private void attack(LivingEntity target) {
        ItemStack weapon = me.body.weapon();
        equip(weapon);
        me.gaze.at(target, Gaze.WORK, 5);
        double d = me.distanceTo(target);
        boolean swelling = target instanceof Creeper creeper && creeper.getSwellDir() > 0;
        if (retreat > 0 || swelling && d < 5) {
            retreat--;
            if (me.walker.idle()) {
                Vec3 away = DefaultRandomPos.getPosAway(me, 8, 4, target.position());
                if (away != null) me.walker.go(away, true);
            }
            shield(true);
            return;
        }
        if (d > 2.3) me.walker.go(target.position(), d > 4);
        else me.walker.stop();
        int cooldown = weapon.getItem() instanceof AxeItem ? 20 : 12;
        if (d <= 2.8 && now() - lastHit >= cooldown) {
            shield(false);
            lastHit = now();
            me.swing(InteractionHand.MAIN_HAND);
            if (me.doHurtTarget(target) && !weapon.isEmpty()) weapon.hurtAndBreak(1, me, e -> { });
            if (target instanceof Creeper) retreat = 22;
        } else if (target instanceof Monster) {
            shield(d < 4 || target instanceof AbstractSkeleton);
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

    /**
     * Охота: найти нужное животное, подойти, убить, подобрать добычу. По поручению идёт и на одиночное;
     * сам по себе не выбивает стадо меньше трёх и не трогает животных у вашего дома.
     */
    private class Hunt implements Task {
        private Animal prey;
        private Mover mover = new Mover();
        private Vec3 wander, fell;
        private int searches, collecting;

        private String species() {
            var job = mind().job();
            return goal == Goal.HUNT && job != null ? job.target : "";
        }

        private String kind(Animal a) {
            var key = ForgeRegistries.ENTITY_TYPES.getKey(a.getType());
            return key == null ? "" : key.getPath();
        }

        private Animal find() {
            String wanted = species();
            boolean ordered = goal == Goal.HUNT;
            List<Animal> all = level().getEntitiesOfClass(Animal.class, me.getBoundingBox().inflate(40, 12, 40),
                    a -> a.isAlive() && (a instanceof Cow || a instanceof Pig || a instanceof Sheep || a instanceof Rabbit
                            || a instanceof Chicken) && !a.isBaby() && !a.hasCustomName() && !a.isLeashed());
            return all.stream().filter(a -> wanted.isEmpty() || kind(a).equals(wanted))
                    .filter(a -> ordered || !nearPlayerHome(a.blockPosition())
                            && all.stream().filter(b -> b.getType() == a.getType()).count() >= 3)
                    .min(java.util.Comparator.comparingDouble(me::distanceToSqr)).orElse(null);
        }

        public String tick() {
            if (fell != null) return collect();
            if (prey != null && prey.isDeadOrDying()) {
                fell = prey.position();
                mover = new Mover();
                return null;
            }
            if (prey == null || prey.isRemoved()) {
                prey = find();
                if (prey == null) return search();
                mover = new Mover();
                wander = null;
            }
            if (me.distanceTo(prey) > 3 || !me.hasLineOfSight(prey)) {
                String r = mover.go(prey.getEyePosition(), 2.6, 1.3);
                if (r != null && !r.isEmpty()) return "не могу подобраться к добыче: " + r;
                if (r != null) mover = new Mover();
                return null;
            }
            attack(prey);
            return null;
        }

        private String search() {
            if (wander == null) {
                if (++searches > 4) return "поблизости не нашёл: " + Words.animal(species());
                wander = LandRandomPos.getPos(me, 32, 8);
                mover = new Mover();
                return null;
            }
            if (mover.go(wander.add(0, 1.5, 0), 3.0, 1.0) != null) wander = null;
            return null;
        }

        private String collect() {
            List<ItemEntity> drops = level().getEntitiesOfClass(ItemEntity.class,
                    new AABB(BlockPos.containing(fell)).inflate(5, 3, 5));
            if (++collecting > 25 && (drops.isEmpty() || collecting > 160)) {
                mind().killed(kind(prey));
                return "";
            }
            if (!drops.isEmpty() && mover.go(drops.get(0).position().add(0, 1.4, 0), 1.8, 1.0) != null) mover = new Mover();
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
        boolean bareHands;

        String hit(BlockPos pos) {
            BlockState state = level().getBlockState(pos);
            if (state.isAir()) return "";
            if (!ForgeEventFactory.getMobGriefingEvent(level(), me)) return "правило mobGriefing запрещает мне ломать блоки";
            float hardness = state.getDestroySpeed(level(), pos);
            if (hardness < 0) return "этот блок нельзя сломать";
            ItemStack tool = me.body.bestTool(state);
            boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
            if (!correct && !bareHands) return "нужна кирка";
            float speed = tool.isEmpty() ? 1f : tool.getDestroySpeed(state);
            int needed = Math.max(1, (int) Math.ceil(hardness * (correct ? 30 : 100) / speed));
            equip(tool);
            me.walker.stop();
            me.gaze.at(Vec3.atCenterOf(pos), Gaze.WORK, 5);
            if (!pos.equals(aimed)) { aimed = pos.immutable(); aim = 7; }
            if (aim > 0) { aim--; return null; }
            me.swing(InteractionHand.MAIN_HAND); // игра сама повторяет взмах с правильным ритмом
            cracking = pos;
            level().destroyBlockProgress(me.getId(), pos, Math.min(9, progress * 10 / needed));
            if (++progress < needed) return null;
            List<ItemStack> drops = correct ? Block.getDrops(state, level(), pos, level().getBlockEntity(pos), me, tool)
                    : List.<ItemStack>of();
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
                        case "axe" -> "stone_axe";
                        case "shovel" -> "stone_shovel";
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
            if (mind().job() != null) mind().finishJob(Sense.look(me), true, "");
            else mind().order = null;
            return "";
        }
    }

    private BlockPos chooseSite(Blueprint b) {
        BlockPos anchor = Sense.pos(mind().memory.fact("buildAnchor"));
        int min = anchor == null ? 0 : 10; // не строить поверх дома игрока
        if (anchor == null) anchor = me.blockPosition();
        for (int r = min; r <= 40; r += 3)
            for (int dx = -r; dx <= r; dx += 3)
                for (int dz = -r; dz <= r; dz += 3) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = anchor.getX() + dx, z = anchor.getZ() + dz;
                    int cx = x + b.width / 2, cz = z + b.depth / 2;
                    if (!level().hasChunkAt(new BlockPos(cx, anchor.getY(), cz))) continue;
                    BlockPos origin = new BlockPos(x, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz), z);
                    if (suitable(origin, b)) return origin;
                }
        return null;
    }

    private static int roofTop(Blueprint b) {
        int top = b.height;
        for (Blueprint.Part part : b.parts) top = Math.max(top, part.y());
        return top;
    }

    private boolean clearable(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL)
                || s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT);
    }

    /** Небольшие неровности допустимы: бугры срежем, ямы засыплем. Воду и чужие постройки обходим. */
    private boolean suitable(BlockPos origin, Blueprint b) {
        int bumps = 0, holes = 0, top = roofTop(b), limit = b.width * b.depth / 3 + 4;
        for (int x = -1; x <= b.width; x++)
            for (int z = -1; z <= b.depth; z++) {
                BlockState ground = level().getBlockState(origin.offset(x, -1, z));
                if (!ground.getFluidState().isEmpty()) return false;
                if (ground.canBeReplaced()) holes++;
                else if (!clearable(ground)) return false;
                for (int y = 0; y <= top; y++) {
                    BlockState s = level().getBlockState(origin.offset(x, y, z));
                    if (!s.getFluidState().isEmpty()) return false;
                    if (s.canBeReplaced()) continue;
                    if (!clearable(s)) return false;
                    bumps++;
                }
            }
        return bumps <= limit && holes <= limit;
    }

    private class Build implements Task {
        private final Blueprint plan = mind().blueprint();
        private final Breaker breaker = new Breaker();
        private BlockPos site = Sense.pos(mind().memory.fact("site"));
        private BlockPos spot, clearing;
        private Mover mover = new Mover();

        public String tick() {
            if (site == null) {
                site = chooseSite(plan);
                if (site == null) return "не нашёл достаточно ровного свободного места " + plan.width + "×" + plan.depth;
                mind().memory.learn("site", Sense.text(site));
                mind().memory.remember(now(), "build", "Выбрал место для стройки: " + Sense.text(site), 7);
                return null;
            }
            // Расчистка делается один раз: потом на этих местах стоят уже его собственные блоки
            if (!Sense.text(site).equals(mind().memory.fact("cleared"))) return clear();
            int beat = me.tickCount % 8;
            boolean waiting = false;
            for (Blueprint.Part part : plan.parts) {
                BlockPos pos = site.offset(part.x(), part.y(), part.z());
                if (!level().getBlockState(pos).canBeReplaced()) continue;
                ItemStack stack = material(part.role());
                if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) {
                    waiting |= !part.role().optional() && part.role() != Blueprint.Role.FLOOR;
                    continue;
                }
                if (!near(pos)) return walkTo(pos);
                if (beat == 0) me.gaze.at(Vec3.atCenterOf(pos), Gaze.WORK, 8);
                if (beat != 5) return null;
                if (build(pos, item.getBlock(), part.role())) stack.shrink(1);
                else {
                    // Стою там, где должен быть блок: отойти и вернуться к нему
                    spot = null;
                    Vec3 aside = LandRandomPos.getPos(me, 4, 2);
                    if (aside != null) me.walker.go(aside, false);
                }
                return null;
            }
            if (waiting) return ""; // материалы кончились: планировщик добудет ещё
            BlockPos center = site.offset(plan.width / 2, 0, plan.depth / 2);
            mind().memory.learn("home", Sense.text(center));
            mind().memory.learn("chest", Sense.text(site.offset(plan.width - 2, 0, plan.depth - 2)));
            mind().memory.remember(now(), "home", "Я построил: " + mind().spec().describe(), 9);
            me.say("Постройка готова: " + mind().spec().describe() + ". Заходи: " + Sense.text(center));
            return "";
        }

        private String clear() {
            if (clearing == null) {
                for (BlockPos p : BlockPos.betweenClosed(site, site.offset(plan.width - 1, roofTop(plan), plan.depth - 1))) {
                    BlockState s = level().getBlockState(p);
                    if (!s.canBeReplaced() && clearable(s)) {
                        clearing = p.immutable();
                        mover = new Mover();
                        break;
                    }
                }
                if (clearing == null) { mind().memory.learn("cleared", Sense.text(site)); return null; }
            }
            if (me.getEyePosition().distanceTo(Vec3.atCenterOf(clearing)) > 5) {
                String r = mover.go(Vec3.atCenterOf(clearing), 4.5, 1.0);
                return r == null || r.isEmpty() ? null : r;
            }
            breaker.bareHands = true;
            String r = breaker.hit(clearing);
            if (r == null) return null;
            clearing = null;
            return r.isEmpty() ? null : r;
        }

        private boolean near(BlockPos pos) {
            return Math.hypot(pos.getX() + 0.5 - me.getX(), pos.getZ() + 0.5 - me.getZ()) <= 5
                    && pos.getY() - me.getY() <= 9;
        }

        private String walkTo(BlockPos pos) {
            BlockPos wanted = new BlockPos(Mth.clamp(pos.getX(), site.getX() + 1, site.getX() + plan.width - 2), site.getY(),
                    Mth.clamp(pos.getZ(), site.getZ() + 1, site.getZ() + plan.depth - 2));
            if (!wanted.equals(spot)) {
                spot = wanted;
                mover = new Mover();
            }
            String r = mover.go(Vec3.atBottomCenterOf(spot).add(0, 1.6, 0), 1.6, 1.0);
            if (r != null && !r.isEmpty()) return r;
            if (r != null) spot = null;
            return null;
        }

        private ItemStack material(Blueprint.Role role) {
            return switch (role) {
                case WALL -> blocks(mind().spec().material());
                case ROOF -> blocks(mind().spec().material().isEmpty() ? "wood" : mind().spec().material());
                case CORNER -> me.body.find("log").isEmpty() ? blocks(mind().spec().material()) : me.body.find("log");
                case FLOOR -> {
                    ItemStack dirt = me.body.find("scaffold");
                    yield dirt.isEmpty() ? blocks("") : dirt;
                }
                case WINDOW -> me.body.find("glass").isEmpty() ? me.body.find("fence") : me.body.find("glass");
                case DOOR -> me.body.find("door");
                case TABLE -> me.body.find("table");
                case CHEST -> me.body.find("chest");
                case FURNACE -> me.body.find("furnace");
                case TORCH -> me.body.find("torch");
            };
        }

        /** Блок по пожеланию, а если такого нет — любой выданный строительный; берём тот, которого больше. */
        private ItemStack blocks(String wish) {
            ItemStack preferred = ItemStack.EMPTY, any = ItemStack.EMPTY;
            for (int i = 0; i < me.inventory.getContainerSize(); i++) {
                ItemStack s = me.inventory.getItem(i);
                if (!Body.matches("block", s)) continue;
                var key = ForgeRegistries.ITEMS.getKey(s.getItem());
                String path = key == null ? "" : key.getPath();
                boolean fits = switch (wish) {
                    case "stone" -> path.contains("stone") && !path.contains("sandstone") || path.contains("deepslate");
                    case "wood" -> path.endsWith("_planks");
                    case "brick" -> path.contains("brick");
                    case "sandstone" -> path.contains("sandstone");
                    default -> false;
                };
                if (fits && s.getCount() > preferred.getCount()) preferred = s;
                if (s.getCount() > any.getCount()) any = s;
            }
            return preferred.isEmpty() ? any : preferred;
        }

        private boolean build(BlockPos pos, Block block, Blueprint.Role role) {
            if (role != Blueprint.Role.DOOR) return place(pos, block.defaultBlockState());
            BlockState door = block.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
            if (!level().getBlockState(pos.above()).canBeReplaced()) return false;
            level().setBlock(pos, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
            level().setBlock(pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
            me.swing(InteractionHand.MAIN_HAND);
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
