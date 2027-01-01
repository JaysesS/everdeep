package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Turret;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

record TurretFire(ServerLevel level, long battle) implements Turret.Field {
    private static final Direction[] SIDES = Direction.values();
    private static final ResourceKey<DamageType> ARROW = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "turret"));

    static void tick(ServerLevel level, SiegeData data) {
        var siege = data.siege();
        var field = new TurretFire(level, siege.battleId());
        for (var cell : siege.installedTurrets()) {
            var pos = SiegeData.pos(cell);
            if (!level.isLoaded(pos)) continue;
            if (!(level.getBlockState(pos).getBlock() instanceof TurretBlock)) {
                siege.removeTurret(cell);
                data.setDirty();
            } else if (siege.fireTurret(cell, level.getGameTime(), field)) data.setDirty();
        }
    }

    private Mob enemy(UUID id) {
        if (level.getEntity(id) instanceof Mob mob && mob.isAlive() && !mob.isRemoved()
                && WaveAttack.battleOf(mob) == battle) return mob;
        return null;
    }

    @Override public Turret.Target target(UUID id) {
        var mob = enemy(id);
        if (mob == null) return null;
        var point = mob.getBoundingBox().getCenter();
        return new Turret.Target(id, point.x, point.y, point.z);
    }

    @Override public boolean visible(Cell pos, Turret.Target target) {
        return visible(block -> level.getBlockState(block).getCollisionShape(level, block), pos, target);
    }

    static boolean visible(Function<BlockPos, VoxelShape> collision, Cell pos, Turret.Target target) {
        var origin = SiegeData.pos(pos);
        var start = Vec3.atCenterOf(origin);
        var end = new Vec3(target.x(), target.y(), target.z());
        var neighbor = new BlockPos.MutableBlockPos();
        return BlockGetter.traverseBlocks(start, end, collision, (shapes, block) -> {
            if (!origin.equals(block) && shapes.apply(block).clip(start, end, block) != null) return false;
            // Fences, walls and moving blocks can protrude through the face of an adjacent cell.
            for (var side : SIDES) {
                neighbor.setWithOffset(block, side);
                if (origin.equals(neighbor)) continue;
                var shape = shapes.apply(neighbor);
                var axis = side.getAxis();
                boolean protrudes = side.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? shape.min(axis) < 0 : shape.max(axis) > 1;
                if (protrudes && shape.clip(start, end, neighbor) != null) return false;
            }
            return null;
        }, shapes -> true);
    }

    @Override public void hit(Turret.Shot shot) {
        var target = shot.target();
        var mob = enemy(target.id());
        if (mob == null) return;
        var pos = SiegeData.pos(shot.origin());
        var start = Vec3.atCenterOf(pos);
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ARROW);
        apply(shot, mob.getDisplayName(), damage -> {
            mob.hurt(new DamageSource(type, start), (float) damage);
            return mob.getHealth();
        }, level.players().stream().map(player -> new Viewer(player.position(),
                message -> player.displayClientMessage(message, true))).toList());
        level.playSound(null, pos, SoundEvents.CROSSBOW_SHOOT, SoundSource.BLOCKS, 1, 1);
        var end = new Vec3(target.x(), target.y(), target.z());
        for (int step = 1; step <= 8; step++) {
            var point = start.lerp(end, step / 8.0);
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    record Viewer(Vec3 position, Consumer<Component> show) {}

    static void apply(Turret.Shot shot, Component target, DoubleFunction<Float> hurt, Iterable<Viewer> viewers) {
        float health = hurt.apply(shot.damage());
        var message = Component.translatable("everdeep.turret.shot", target, health,
                Component.translatable("everdeep.turret.ammo", shot.remaining(), Turret.CAPACITY), shot.range());
        for (var viewer : viewers) {
            var pos = viewer.position();
            if (shot.visibleTo(pos.x, pos.y, pos.z)) viewer.show().accept(message);
        }
    }
}
