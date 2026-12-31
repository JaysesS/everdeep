package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.mixin.ClimberAccess;
import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Traps;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

record WaveAssault(ServerLevel level, Mob mob, Assault.Aim aim, SiegeData data) {
    static void takeControl(Mob mob) {
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.goalSelector.removeAllGoals(goal -> !(goal instanceof FloatGoal));
        mob.setTarget(null);
        stop(mob.getNavigation());
    }

    // Collect the wave's observations before anyone changes a wall.
    static final class Orders {
        private final SiegeData data;
        private final long tick;
        final List<CoreAttack> attacks = new ArrayList<>();
        final List<Breach.Blow> blows = new ArrayList<>();
        private final List<Route.Options> choices = new ArrayList<>();
        private final Map<UUID, Consumer<Route>> walkers = new HashMap<>();

        Orders(SiegeData data, long tick) {
            this.data = data;
            this.tick = tick;
        }

        boolean consider(Route.Options options, Consumer<Route> follow) {
            if (options.isEmpty()) return false;
            choices.add(options);
            walkers.put(options.mob().enemy(), follow);
            return true;
        }

        void follow(Breach.World walls) {
            var routes = data.siege().routes(tick, choices, walls);
            walkers.forEach((id, follow) -> follow.accept(routes.get(id)));
        }
    }

    record Advance(Assault.Aim aim, PathNavigation navigation, Vec3 destination, BooleanSupplier present,
                   Supplier<StrandedEnemy> stranded) {
        void issue(Orders orders, Assault.Order order, boolean switched, BooleanSupplier takePosition,
                   BooleanSupplier survey) {
            var movement = navigate(navigation, order, switched, destination, takePosition, survey);
            var id = aim.attacker().enemy();
            var follow = orders.walkers.get(id);
            if (movement != Assault.Movement.TO_CORE && follow == null) return;
            // Wait for the shared choice before relocating anyone. A direct approach has
            // already started, a failed survey still needs its ordinary approach.
            orders.walkers.put(id, route -> {
                if (!present.getAsBoolean()) return;
                if (follow != null && route != null) {
                    follow.accept(route);
                    return;
                }
                if (follow != null) approachCore(navigation, destination);
                stranded.get().afterApproach(navigation, orders.data, orders.tick, aim);
            });
        }
    }

    static void approach(ServerLevel level, SiegeData data, List<Participant> online) {
        var siege = data.siege();
        var orders = new Orders(data, level.getGameTime());
        var walls = data.walls(level);
        if (siege.restoreDoors(walls)) data.setDirty();
        for (var entity : data.battleEntities.loaded()) {
            if (!(entity instanceof Mob mob) || !mob.isAlive() || mob.level() != level
                    || WaveAttack.battleOf(mob) != siege.battleId() || level.getEntity(mob.getUUID()) != mob
                    || !level.isPositionEntityTicking(mob.blockPosition())) continue;
            var enemy = new Assault(mob.getUUID(), mob.getX(), mob.getY(), mob.getZ());
            var players = level.players().stream().map(p -> new Assault.Defender(p.getUUID(), p.getX(), p.getY(), p.getZ(),
                    !p.isInvisible() && mob.hasLineOfSight(p), p.isAlive(), p.isSpectator(), p.isCreative())).toList();
            siege.aim(level.getGameTime(), enemy, players).ifPresent(aim ->
                    new WaveAssault(level, mob, aim, data).act(orders, walls));
        }
        orders.follow(walls);
        var hits = siege.strikeCore(level.getGameTime(), orders.attacks, online);
        if (!hits.isEmpty()) {
            data.setDirty();
            hits.forEach((id, part) -> {
                if (level.getEntity(id) instanceof Mob mob) hitCore(level, mob, part);
            });
        }
        if (siege.breach(level.getGameTime(), orders.blows, walls)) data.setDirty();
    }

    private void act(Orders orders, SiegeWalls walls) {
        var target = aim.atCore() ? null : level.getEntity(aim.defender());
        if (!aim.atCore() && !(target instanceof ServerPlayer)) return;
        var player = (ServerPlayer) target;
        var eye = mob.getEyePosition();
        var order = aim.order(eye.x, eye.y, eye.z, part -> visible(eye, part), bow(mob),
                player != null && mob.isWithinMeleeAttackRange(player));
        boolean switched = mob.getTarget() != player;
        if (switched) mob.setTarget(player);
        mob.setCustomName(SiegeMessages.target(mob.getName(), order, id -> player.getName()));
        if (player != null) mob.getLookControl().setLookAt(player, 30, 30);
        var destination = player == null ? Vec3.atBottomCenterOf(SiegeData.pos(aim.center()).above()) : player.position();
        var traps = traps();
        var advance = new Advance(aim, mob.getNavigation(), destination,
                () -> mob.isAlive() && level.getEntity(mob.getUUID()) == mob,
                () -> StrandedEnemy.in(level, data.siege().view().orElseThrow(), mob));
        int observations = orders.choices.size();
        advance.issue(orders, order, switched,
                () -> new AssaultPath().takePosition(mob, aim, feet -> clearShot(feet, player), traps),
                () -> survey(orders, walls, traps));
        if (orders.choices.size() == observations) {
            orders.choices.add(new Route.Options(aim.attacker(), List.of(), Map.of(), this::seesPassage));
        }
        switch (order.action()) {
            case HIT_CORE -> orders.attacks.add(order.attack());
            case MELEE -> {
                mob.swing(InteractionHand.MAIN_HAND);
                mob.doHurtTarget(player);
            }
            case SHOOT -> ((AbstractSkeleton) mob).performRangedAttack(player, 1.0F);
        }
    }

    private boolean survey(Orders orders, SiegeWalls walls, Traps traps) {
        var navigation = mob.getNavigation();
        var builder = data.siege().builder().filter(b -> b.enemy().equals(mob.getUUID())).orElse(null);
        var terrain = builder == null ? null : new BuilderTerrain.Loaded(level);
        if (navigation.getPath() instanceof AssaultPath.CrossingPath crossing) {
            if (terrain != null && crossing.usable(terrain)) return true;
            stop(navigation);
        }
        if (!mob.onGround() || builder != null && builder.supply() == 0) builder = null;
        var obstacle = aim.barrier(mob.getBbWidth(), mob.getBbHeight(), this::collisions);
        if (obstacle.isEmpty() ? builder == null : walls.block(obstacle.get()) == null) return false;
        var path = new AssaultPath();
        var survey = path.survey(mob, aim, obstacle.orElse(null), this::collisions, this::seesPassage, traps,
                builder, terrain);
        return orders.consider(survey.choices(), route -> {
            if (!route.construction().isEmpty()) {
                if (path.cross(navigation, data, level.getGameTime(), survey.way(), route, terrain)) {
                    mob.swing(InteractionHand.MAIN_HAND);
                }
            } else path.follow(navigation, mob.getUUID(), route, blow -> attackObstacle(orders.blows, blow));
        });
    }

    private boolean seesPassage(Cell feet) {
        return ray(mob.getEyePosition(), Vec3.atCenterOf(SiegeData.pos(feet))).getType() == HitResult.Type.MISS;
    }

    private Traps traps() {
        for (var enemy : Wave.Enemy.values()) {
            if (WaveAttack.type(enemy) != mob.getType()) continue;
            var sight = new TrapSight(pos -> TrapSight.Block.read(level, pos), this::ray);
            return sight.observe(enemy, mob.getEyePosition());
        }
        return Traps.NONE;
    }

    private void attackObstacle(List<Breach.Blow> blows, Breach.Blow blow) {
        blows.add(blow);
        var target = Vec3.atCenterOf(SiegeData.pos(blow.part()));
        mob.getLookControl().setLookAt(target.x, target.y, target.z);
        mob.swing(InteractionHand.MAIN_HAND);
    }

    private List<Breach.Shape> collisions(double dx, double dz) {
        var shapes = new ArrayList<Breach.Shape>();
        var area = mob.getBoundingBox().expandTowards(dx, 0, dz);
        var blocks = new BlockCollisions<>(level, mob, area, false,
                (pos, shape) -> Map.entry(SiegeData.cell(pos), shape));
        while (blocks.hasNext()) {
            var block = blocks.next();
            var part = block.getKey();
            block.getValue().forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                    shapes.add(new Breach.Shape(part, x0, y0, z0, x1, y1, z1)));
        }
        return shapes;
    }

    static Assault.Movement navigate(PathNavigation navigation, Assault.Order order, boolean switched,
                                     Vec3 destination, BooleanSupplier takePosition, BooleanSupplier survey) {
        if (switched) stop(navigation);
        var movement = order.move(takePosition, survey);
        switch (movement) {
            case STOP -> stop(navigation);
            case POSITIONED, WAIT_FOR_ROUTE -> {}
            case TO_CORE -> approachCore(navigation, destination);
            case PURSUE -> refreshPath(navigation, destination, 0);
        }
        return movement;
    }

    static void approachCore(PathNavigation navigation, Vec3 destination) {
        var path = navigation.getPath();
        if (path != null && !path.isDone() && !(path instanceof AssaultPath.LocalPath)) {
            var target = path.getTarget();
            var core = BlockPos.containing(destination);
            if (target.getX() == core.getX() && target.getZ() == core.getZ()) {
                refreshPath(navigation, destination, 1);
                return;
            }
        }
        if (path != null) stop(navigation);
        navigation.moveTo(destination.x, destination.y, destination.z, 1);
        cancelRecalculation(navigation);
    }

    private static void refreshPath(PathNavigation navigation, Vec3 destination, int accuracy) {
        // The next siege order refreshes the path. A block update between orders could
        // otherwise force a recalculation in midair, discarding a still usable path.
        var path = navigation.createPath(destination.x, destination.y, destination.z, accuracy);
        if (path != null) navigation.moveTo(path, 1);
        cancelRecalculation(navigation);
    }

    private boolean clearShot(Cell feet, ServerPlayer player) {
        var eye = eye(feet);
        if (player != null) return ray(eye, player.getEyePosition()).getType() == HitResult.Type.MISS;
        return new CoreAttack(mob.getUUID(), null, eye.x, eye.y, eye.z, part -> visible(eye, part), true)
                .nearestPart(aim.center()).isPresent();
    }

    static void stop(PathNavigation navigation) {
        navigation.stop();
        cancelRecalculation(navigation);
        if (navigation instanceof ClimberAccess climber) climber.everdeep$climbTarget(null);
    }

    private static void cancelRecalculation(PathNavigation navigation) {
        // A later vanilla recomputation clears the current route before testing if it can build a new one.
        var access = (NavigationAccess) navigation;
        access.everdeep$delayed(false);
        access.everdeep$destination(null);
    }

    private static boolean bow(Mob mob) {
        return mob instanceof AbstractSkeleton && mob.isHolding(Items.BOW);
    }

    private Vec3 eye(Cell feet) {
        double floor = WalkNodeEvaluator.getFloorLevel(level, SiegeData.pos(feet));
        return new Vec3(feet.x() + 0.5, floor + mob.getEyeHeight(), feet.z() + 0.5);
    }

    private boolean visible(Vec3 eye, Cell part) {
        var pos = SiegeData.pos(part);
        if (!(level.getBlockState(pos).getBlock() instanceof CoreBlock)) return false;
        var hit = ray(eye, Vec3.atCenterOf(pos));
        return hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos());
    }

    private BlockHitResult ray(Vec3 eye, Vec3 target) {
        return level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
    }

    private static void hitCore(ServerLevel level, Mob mob, Cell part) {
        var target = Vec3.atCenterOf(SiegeData.pos(part));
        mob.getLookControl().setLookAt(target.x, target.y, target.z);
        mob.swing(InteractionHand.MAIN_HAND);
        if (!bow(mob)) return;
        mob.playSound(SoundEvents.SKELETON_SHOOT, 1, 1);
        var eye = mob.getEyePosition();
        int steps = (int) Math.ceil(eye.distanceTo(target));
        for (int i = 1; i <= steps; i++) {
            var point = eye.lerp(target, (double) i / steps);
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }
}
