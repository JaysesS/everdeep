package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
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
        mob.getNavigation().stop();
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
        if (mob.getTarget() != player) {
            mob.setTarget(player);
            mob.getNavigation().stop();
        }
        mob.setCustomName(SiegeMessages.target(mob.getName(), player == null ? null : player.getName()));
        if (player == null) approachCore(attacks);
        else pursue(player);
    }

    private void pursue(ServerPlayer player) {
        mob.getLookControl().setLookAt(player, 30, 30);
        if (bow(mob)) {
            if (aim.canShootPlayer(mob.getX(), mob.getY(), mob.getZ())) {
                mob.getNavigation().stop();
                ((AbstractSkeleton) mob).performRangedAttack(player, 1.0F);
                return;
            }
            if (new ArcherPath().follow(mob, aim, feet -> {
                var eye = eye(feet);
                return aim.canShootPlayer(eye.x, eye.y - mob.getEyeHeight(), eye.z)
                        && ray(eye, player.getEyePosition()).getType() == HitResult.Type.MISS;
            })) return;
        } else if (mob.isWithinMeleeAttackRange(player)) {
            mob.getNavigation().stop();
            mob.swing(InteractionHand.MAIN_HAND);
            mob.doHurtTarget(player);
            return;
        }
        mob.getNavigation().moveTo(player, 1);
    }

    private void approachCore(List<CoreAttack> attacks) {
        var attack = attackFrom(mob.getEyePosition());
        if (attack.nearestPart(aim.center()).isPresent()) {
            mob.getNavigation().stop();
            attacks.add(attack);
            return;
        }
        if (bow(mob) && new ArcherPath().follow(mob, aim,
                feet -> attackFrom(eye(feet)).nearestPart(aim.center()).isPresent())) return;
        if (mob.getNavigation().isDone()) {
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

    private CoreAttack attackFrom(Vec3 eye) {
        return new CoreAttack(mob.getUUID(), null, eye.x, eye.y, eye.z, part -> {
            var pos = SiegeData.pos(part);
            if (!(level.getBlockState(pos).getBlock() instanceof CoreBlock)) return false;
            var hit = ray(eye, Vec3.atCenterOf(pos));
            return hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos());
        }, bow(mob));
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
