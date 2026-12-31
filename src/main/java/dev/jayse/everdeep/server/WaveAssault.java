package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.mixin.ClimberAccess;
import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

record WaveAssault(ServerLevel level, Mob mob, Assault.Aim aim) {
    static void takeControl(Mob mob) {
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.goalSelector.removeAllGoals(goal -> !(goal instanceof FloatGoal));
        mob.setTarget(null);
        stop(mob.getNavigation());
    }

    static void approach(ServerLevel level, SiegeData data, List<Participant> online) {
        var siege = data.siege();
        var attacks = new ArrayList<CoreAttack>();
        for (var entity : data.battleEntities.loaded()) {
            if (!(entity instanceof Mob mob) || !mob.isAlive() || mob.level() != level
                    || WaveAttack.battleOf(mob) != siege.battleId() || level.getEntity(mob.getUUID()) != mob
                    || !level.isPositionEntityTicking(mob.blockPosition())) continue;
            var enemy = new Assault(mob.getUUID(), mob.getX(), mob.getY(), mob.getZ());
            var players = level.players().stream().map(p -> new Assault.Defender(p.getUUID(), p.getX(), p.getY(), p.getZ(),
                    !p.isInvisible() && mob.hasLineOfSight(p), p.isAlive(), p.isSpectator(), p.isCreative())).toList();
            siege.aim(level.getGameTime(), enemy, players).ifPresent(aim -> new WaveAssault(level, mob, aim).act(attacks));
        }
        var hits = siege.strikeCore(level.getGameTime(), attacks, online);
        if (!hits.isEmpty()) {
            data.setDirty();
            hits.forEach((id, part) -> {
                if (level.getEntity(id) instanceof Mob mob) hitCore(level, mob, part);
            });
        }
    }

    private void act(List<CoreAttack> attacks) {
        var target = aim.atCore() ? null : level.getEntity(aim.defender());
        if (!aim.atCore() && !(target instanceof ServerPlayer)) return;
        var player = (ServerPlayer) target;
        var eye = mob.getEyePosition();
        var order = aim.order(eye.x, eye.y, eye.z, part -> visible(eye, part), bow(mob),
                player != null && mob.isWithinMeleeAttackRange(player));
        if (mob.getTarget() != player) {
            mob.setTarget(player);
            stop(mob.getNavigation());
        }
        mob.setCustomName(SiegeMessages.target(mob.getName(), order, id -> level.getEntity(id).getName()));
        if (player != null) mob.getLookControl().setLookAt(player, 30, 30);
        switch (order.action()) {
            case HIT_CORE -> {
                stop(mob.getNavigation());
                attacks.add(order.attack());
            }
            case MELEE -> {
                stop(mob.getNavigation());
                mob.swing(InteractionHand.MAIN_HAND);
                mob.doHurtTarget(player);
            }
            case SHOOT -> {
                stop(mob.getNavigation());
                ((AbstractSkeleton) mob).performRangedAttack(player, 1.0F);
            }
            case SEEK_SHOT -> {
                if (!new ArcherPath().follow(mob, aim, feet -> clearShot(feet, player))) advance(player);
            }
            case ADVANCE -> advance(player);
        }
    }

    private boolean clearShot(Cell feet, ServerPlayer player) {
        var eye = eye(feet);
        if (player != null) return ray(eye, player.getEyePosition()).getType() == HitResult.Type.MISS;
        return new CoreAttack(mob.getUUID(), null, eye.x, eye.y, eye.z, part -> visible(eye, part), true)
                .nearestPart(aim.center()).isPresent();
    }

    static void stop(PathNavigation navigation) {
        navigation.stop();
        // Vanilla stop() only forgets the current path, not pending or climbing destinations.
        var access = (NavigationAccess) navigation;
        access.everdeep$delayed(false);
        access.everdeep$destination(null);
        if (navigation instanceof ClimberAccess climber) climber.everdeep$climbTarget(null);
    }

    static boolean pursue(PathNavigation navigation, Vec3 player) {
        return navigation.moveTo(player.x, player.y, player.z, 0, 1);
    }

    private void advance(ServerPlayer player) {
        if (player != null) {
            pursue(mob.getNavigation(), player.position());
        } else if (mob.getNavigation().isDone()) {
            var center = aim.center();
            mob.getNavigation().moveTo(center.x() + 0.5, center.y() + 1, center.z() + 0.5, 1);
        }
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
