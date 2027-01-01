package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.WeaponItem;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Weapon;
import java.util.UUID;
import java.util.function.Consumer;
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

record WeaponFire(ServerLevel level, long battle) implements Weapon.Field {
    private static final Direction[] SIDES = Direction.values();
    private static final ResourceKey<DamageType> ARROW = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "turret"));
    private static final ResourceKey<DamageType> STONE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "stone_launcher"));

    static void tick(ServerLevel level, SiegeData data) {
        var siege = data.siege();
        var field = new WeaponFire(level, siege.battleId());
        for (var cell : siege.installedWeapons()) {
            var pos = SiegeData.pos(cell);
            if (!level.isLoaded(pos)) continue;
            if (!(level.getBlockState(pos).getBlock() instanceof WeaponBlock block)
                    || siege.weaponAt(cell).map(Weapon::kind).orElse(null) != block.kind()) {
                siege.removeWeapon(cell);
                data.setDirty();
            } else if (siege.fireWeapon(cell, level.getGameTime(), field)) data.setDirty();
        }
    }

    private Mob enemy(UUID id) {
        if (level.getEntity(id) instanceof Mob mob && mob.isAlive() && !mob.isRemoved()
                && WaveAttack.battleOf(mob) == battle) return mob;
        return null;
    }

    @Override public Weapon.Target target(UUID id) {
        var mob = enemy(id);
        if (mob == null) return null;
        var point = mob.getBoundingBox().getCenter();
        return new Weapon.Target(id, point.x, point.y, point.z);
    }

    @Override public boolean visible(Cell pos, Weapon.Target target) {
        return visible(this::collision, pos, target);
    }

    @Override public boolean exposed(Weapon.Target impact, Weapon.Target target) {
        return exposed(this::collision, impact, target);
    }

    private VoxelShape collision(BlockPos block) {
        return level.getBlockState(block).getCollisionShape(level, block);
    }

    static boolean visible(Function<BlockPos, VoxelShape> collision, Cell pos, Weapon.Target target) {
        var origin = SiegeData.pos(pos);
        return clear(collision, origin, Vec3.atCenterOf(origin), target);
    }

    static boolean exposed(Function<BlockPos, VoxelShape> collision, Weapon.Target impact, Weapon.Target target) {
        return clear(collision, null, new Vec3(impact.x(), impact.y(), impact.z()), target);
    }

    private static boolean clear(Function<BlockPos, VoxelShape> collision, BlockPos origin, Vec3 start, Weapon.Target target) {
        var end = new Vec3(target.x(), target.y(), target.z());
        var neighbor = new BlockPos.MutableBlockPos();
        return BlockGetter.traverseBlocks(start, end, collision, (shapes, block) -> {
            if (!block.equals(origin) && shapes.apply(block).clip(start, end, block) != null) return false;
            // Fences, walls and moving blocks can protrude through the face of an adjacent cell.
            for (var side : SIDES) {
                neighbor.setWithOffset(block, side);
                if (neighbor.equals(origin)) continue;
                var shape = shapes.apply(neighbor);
                var axis = side.getAxis();
                boolean protrudes = side.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? shape.min(axis) < 0 : shape.max(axis) > 1;
                if (protrudes && shape.clip(start, end, neighbor) != null) return false;
            }
            return null;
        }, shapes -> true);
    }

    @Override public void hit(Weapon.Shot shot) {
        var target = shot.target();
        var pos = SiegeData.pos(shot.origin());
        var start = Vec3.atCenterOf(pos);
        boolean stone = shot.kind() == Weapon.Kind.LAUNCHER;
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(stone ? STONE : ARROW);
        apply(shot, (id, damage) -> {
            var mob = enemy(id);
            if (mob == null) return null;
            mob.hurt(new DamageSource(type, start), damage);
            return new Health(mob.getDisplayName(), mob.getHealth());
        }, level.players().stream().map(player -> new Viewer(player.position(),
                message -> player.displayClientMessage(message, true))).toList());
        level.playSound(null, pos, stone ? SoundEvents.PISTON_EXTEND : SoundEvents.CROSSBOW_SHOOT,
                SoundSource.BLOCKS, 1, 1);
        var end = new Vec3(target.x(), target.y(), target.z());
        if (stone) {
            level.playSound(null, BlockPos.containing(end), SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1, .7f);
            level.sendParticles(ParticleTypes.POOF, end.x, end.y, end.z, 12, .5, .5, .5, .08);
        }
        for (int step = 1; step <= 8; step++) {
            var point = start.lerp(end, step / 8.0);
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    record Viewer(Vec3 position, Consumer<Component> show) {}

    record Health(Component name, float remaining) {}

    interface Damage {
        Health hurt(UUID id, float amount);
    }

    static void apply(Weapon.Shot shot, Damage damage, Iterable<Viewer> viewers) {
        var ammo = WeaponItem.ammo(shot.kind(), shot.remaining());
        Component message;
        if (shot.kind() == Weapon.Kind.TURRET) {
            var hit = damage.hurt(shot.target().id(), (float) shot.damage());
            if (hit == null) return;
            message = Component.translatable("everdeep.turret.shot", hit.name(), hit.remaining(), ammo, shot.range());
        } else {
            var group = Component.empty();
            for (var target : shot.hits()) {
                var hit = damage.hurt(target.id(), (float) shot.damage());
                if (hit == null) continue;
                if (!group.getSiblings().isEmpty()) group.append(", ");
                group.append(Component.translatable("everdeep.launcher.hit", hit.name(), hit.remaining()));
            }
            message = Component.translatable("everdeep.launcher.shot", group, ammo, shot.range());
        }
        for (var viewer : viewers) {
            var pos = viewer.position();
            if (shot.visibleTo(pos.x, pos.y, pos.z)) viewer.show().accept(message);
        }
    }
}
