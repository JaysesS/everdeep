package dev.jayse.everdeep.server;

import com.google.common.collect.Iterables;
import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.gear.WeaponItem;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.Projectile.Contact;
import dev.jayse.everdeep.siege.Pusher;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

record WeaponFire(ServerLevel level, long battle) implements Weapon.Field, Pusher.Field {
    private static final ResourceKey<DamageType> ARROW = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "turret"));
    private static final ResourceKey<DamageType> STONE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "stone_launcher"));

    static void tick(ServerLevel level, SiegeData data) {
        var siege = data.siege();
        if (siege.installedWeapons().isEmpty() && siege.projectiles().isEmpty() && siege.pushProtection().isEmpty()) return;
        var field = new WeaponFire(level, siege.battleId());
        long tick = level.getGameTime();
        if (!beginTick(data, tick, field, (x, z) -> WaveAttack.loaded(level, x, z),
                cell -> level.getBlockState(SiegeData.pos(cell)).getBlock() instanceof WeaponBlock block
                        ? block.kind() : null)) return;
        for (var cell : siege.installedWeapons()) {
            var pos = SiegeData.pos(cell);
            if (!level.isLoaded(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.getBlock() instanceof PusherBlock) {
                var face = PusherBlock.face(state);
                if (!siege.pushWeapon(cell, face, tick, field)) continue;
                level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1, .9f);
                data.setDirty();
            } else if (siege.fireWeapon(cell, tick, field)) {
                var weapon = siege.weaponAt(cell).orElseThrow();
                level.playSound(null, pos, weapon.kind() == Weapon.Kind.LAUNCHER ? SoundEvents.PISTON_EXTEND
                        : SoundEvents.CROSSBOW_SHOOT, SoundSource.BLOCKS, 1, 1);
                data.setDirty();
            }
        }
    }

    static boolean beginTick(SiegeData data, long tick, Weapon.Field field, BiPredicate<Integer, Integer> loaded,
                             Function<Cell, Weapon.Kind> installed) {
        var siege = data.siege();
        // After a pause the tickets return before the saved entities in those chunks.
        var area = siege.view().orElseThrow().defenceArea();
        if (!area.fullyLoaded(loaded) || data.missing.pendingIn(area)) return false;
        for (var cell : siege.installedWeapons()) {
            if (siege.discardUnmatchedWeapon(cell, installed.apply(cell))) data.setDirty();
        }
        if (siege.advanceProjectiles(tick, field)) data.setDirty();
        return true;
    }

    private Mob enemy(UUID id) {
        if (level.getEntity(id) instanceof Mob mob && mob.isAlive() && !mob.isRemoved()
                && WaveAttack.battleOf(mob) == battle) return mob;
        return null;
    }

    @Override public Weapon.Target target(UUID id) {
        var mob = enemy(id);
        if (mob == null) return null;
        var box = mob.getBoundingBox();
        var center = box.getCenter();
        return new Weapon.Target(id, new Projectile.Point(center.x, center.y, center.z),
                new Projectile.Point(box.minX, box.minY, box.minZ), new Projectile.Point(box.maxX, box.maxY, box.maxZ));
    }

    @Override public Wave.Rank rank(UUID id) {
        return WaveAttack.rank(enemy(id));
    }

    @Override public boolean push(UUID id, double dx, double dz) {
        var mob = enemy(id);
        if (mob == null) return false;
        var body = mob.getBoundingBox();
        var sweep = body.expandTowards(dx, 0, dz);
        var obstacles = Iterables.concat(level.getCollisions(mob, sweep),
                List.of(level.getWorldBorder().getCollisionShape()));
        var target = new PushedBody(body, mob::trackingPosition, mob::stopRiding, mob::teleportTo);
        if (!target.move(dx, dz, obstacles)) return false;
        WaveAssault.stop(mob.getNavigation());
        mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
        var end = mob.trackingPosition();
        level.sendParticles(ParticleTypes.CLOUD, end.x, end.y + .2, end.z, 7, .22, .1, .22, .025);
        return true;
    }

    interface Teleport {
        void to(double x, double y, double z);
    }

    record PushedBody(AABB box, Supplier<Vec3> trackingPosition, Runnable dismount, Teleport teleport) {
        boolean move(double dx, double dz, Iterable<VoxelShape> obstacles) {
            var axis = dx == 0 ? Direction.Axis.Z : Direction.Axis.X;
            double requested = dx == 0 ? dz : dx;
            double allowed = Shapes.collide(axis, box, obstacles, requested);
            if (allowed * requested <= 0) return false;
            var start = trackingPosition.get();
            var end = start.add(dx == 0 ? 0 : allowed, 0, dz == 0 ? 0 : allowed);
            if (start.distanceToSqr(end) == 0) return false;
            dismount.run();
            teleport.to(end.x, end.y, end.z);
            return trackingPosition.get().distanceToSqr(end) == 0;
        }
    }

    @Override public Contact obstruction(Cell origin, Projectile.Path path) {
        return obstruction(pos -> level.getBlockState(pos).getCollisionShape(level, pos), origin, path);
    }

    private static Vec3 vector(Projectile.Point point) {
        return new Vec3(point.x(), point.y(), point.z());
    }

    static Contact obstruction(Function<BlockPos, VoxelShape> collision, Cell source, Projectile.Path path) {
        var origin = source == null ? null : SiegeData.pos(source);
        var obstacles = path.obstacles();
        class Trace {
            private BlockPos previous;

            boolean alreadyChecked(BlockPos pos) {
                return previous != null && inReach(pos.getX() - previous.getX())
                        && inReach(pos.getY() - previous.getY()) && inReach(pos.getZ() - previous.getZ());
            }

            boolean inReach(int offset) { return offset >= -2 && offset <= 1; }

            void visit(BlockPos block) {
                // A piston can shift a shape by a full block. Its far face can touch this cell from two cells back.
                int x = block.getX(), y = block.getY(), z = block.getZ();
                for (var pos : BlockPos.betweenClosed(x - 2, y - 2, z - 2, x + 1, y + 1, z + 1)) {
                    if (pos.equals(origin) || alreadyChecked(pos)) continue;
                    addShape(obstacles, pos, collision.apply(pos));
                }
                previous = block.immutable();
            }
        }
        if (path.from().equals(path.to())) {
            new Trace().visit(BlockPos.containing(vector(path.from())));
            return obstacles.first();
        }
        return BlockGetter.traverseBlocks(vector(path.from()), vector(path.to()), new Trace(), (trace, block) -> {
            trace.visit(block);
            return null;
        }, trace -> obstacles.first());
    }

    private static void addShape(Projectile.Path.Obstacles obstacles, BlockPos pos, VoxelShape shape) {
        if (shape.isEmpty()) return;
        for (var box : shape.toAabbs()) {
            obstacles.add(pos.getX() + box.minX, pos.getY() + box.minY, pos.getZ() + box.minZ,
                    pos.getX() + box.maxX, pos.getY() + box.maxY, pos.getZ() + box.maxZ);
        }
    }

    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {
        var start = vector(path.from());
        var end = vector(path.to());
        var particle = kind == Weapon.Kind.TURRET ? ParticleTypes.CRIT
                : new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.COBBLESTONE));
        for (int step = 1; step <= 3; step++) {
            var point = start.lerp(end, step / 3.0);
            level.sendParticles(particle, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    @Override public void hit(Weapon.Shot shot) {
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
        if (!shot.blocked() && shot.hits().isEmpty()) return;
        var end = vector(shot.point());
        level.playSound(null, BlockPos.containing(end), stone ? SoundEvents.STONE_BREAK : SoundEvents.ARROW_HIT,
                SoundSource.BLOCKS, 1, stone ? .7f : 1);
        if (stone) level.sendParticles(ParticleTypes.POOF, end.x, end.y, end.z, 12, .5, .5, .5, .08);
    }

    record Viewer(Vec3 position, Consumer<Component> show) {}

    record Health(Component name, float remaining) {}

    interface Damage {
        Health hurt(UUID id, float amount);
    }

    static void apply(Weapon.Shot shot, Damage damage, Iterable<Viewer> viewers) {
        var ammo = WeaponItem.ammo(shot.kind(), shot.remaining());
        var hits = new ArrayList<Health>();
        for (var target : shot.hits()) {
            var hit = damage.hurt(target.id(), (float) shot.damage());
            if (hit != null) hits.add(hit);
        }
        Component message;
        if (hits.isEmpty()) {
            message = Component.translatable(shot.blocked() ? "everdeep.weapon.blocked" : "everdeep.weapon.miss",
                    ammo, shot.range());
        } else if (shot.kind() == Weapon.Kind.TURRET) {
            var hit = hits.getFirst();
            message = Component.translatable("everdeep.turret.shot", hit.name(), hit.remaining(), ammo, shot.range());
        } else {
            var group = Component.empty();
            for (var hit : hits) {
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
