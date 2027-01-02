package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.ProjectileAccess;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;

public final class TrapDamage {
    private static final String TRAP = "everdeep_trap";
    private static final String IGNITER = "everdeep_igniter";
    private static final ThreadLocal<Chain> CHAIN = new ThreadLocal<>();
    private static final ThreadLocal<BlockSource> DISPENSER = new ThreadLocal<>();

    public static float contact(Entity target, BlockPos pos, float amount) {
        if (!(target.level() instanceof ServerLevel level) || !target.getTags().contains(WaveAttack.WAVE)
                || !BaseConstruction.marked(level, pos)) return amount;
        return WaveAttack.incoming(level, target, amount, null, true);
    }

    // Vanilla creates both projectiles and primed TNT synchronously inside dispense().
    public static <T> T dispense(BlockSource source, Supplier<T> action) {
        var previous = DISPENSER.get();
        DISPENSER.set(source);
        try {
            return action.get();
        } finally {
            if (previous == null) DISPENSER.remove();
            else DISPENSER.set(previous);
        }
    }

    record Attack(UUID attacker, boolean trap) {}

    static Attack projectile(ProjectileAccess arrow, CompoundTag saved) {
        return new Attack(arrow.everdeep$ownerId(), saved.getBoolean(TRAP));
    }

    static Attack tnt(CompoundTag saved) {
        return new Attack(saved.hasUUID(IGNITER) ? saved.getUUID(IGNITER) : null, saved.getBoolean(TRAP));
    }

    // onBlockExploded replaces TNT with air before wasExploded spawns its primed entity.
    private record Chain(ServerLevel level, BlockPos pos, boolean marked, UUID igniter) {}

    public static void explode(ServerLevel level, BlockPos pos, Explosion explosion, Runnable action) {
        UUID igniter = switch (explosion.getDirectSourceEntity()) {
            case PrimedTnt tnt -> tnt(tnt.getPersistentData()).attacker();
            case Projectile shot -> ((ProjectileAccess) shot).everdeep$ownerId();
            case null, default -> null;
        };
        chain(level, pos, BaseConstruction.marked(level, pos), igniter, action);
    }

    static void chain(ServerLevel level, BlockPos pos, boolean marked, UUID igniter, Runnable action) {
        var previous = CHAIN.get();
        CHAIN.set(new Chain(level, pos.immutable(), marked, igniter));
        try {
            action.run();
        } finally {
            if (previous == null) CHAIN.remove();
            else CHAIN.set(previous);
        }
    }

    static void prime(ServerLevel level, BlockPos pos, boolean marked, UUID owner, CompoundTag saved) {
        var chain = CHAIN.get();
        if (chain != null && chain.level == level && chain.pos.equals(pos)) {
            marked = chain.marked;
            if (owner == null) owner = chain.igniter;
        }
        if (marked) saved.putBoolean(TRAP, true);
        if (owner != null) saved.putUUID(IGNITER, owner);
    }

    static void launched(ServerLevel level, Entity entity) {
        if (!(entity instanceof Projectile || entity instanceof PrimedTnt)) return;
        if (entity instanceof PrimedTnt tnt) {
            var pos = tnt.blockPosition();
            boolean marked = level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.TNT)
                    && BaseConstruction.marked(level, pos);
            var owner = tnt.getOwner();
            prime(level, pos, marked, owner == null ? null : owner.getUUID(), tnt.getPersistentData());
        }
        if (DISPENSER.get() != null) {
            markLaunch(level, entity.blockPosition(), pos -> BaseConstruction.marked(level, pos), entity.getPersistentData());
        }
    }

    static void markLaunch(ServerLevel level, BlockPos launch, Predicate<BlockPos> marked, CompoundTag saved) {
        var source = DISPENSER.get();
        if (source != null && source.level() == level && source.pos().distManhattan(launch) <= 1
                && marked.test(source.pos())) saved.putBoolean(TRAP, true);
    }

    static Attack source(ServerLevel level, Entity target, DamageSource source) {
        return switch (source.getDirectEntity()) {
            case Projectile shot -> projectile((ProjectileAccess) shot, shot.getPersistentData());
            case PrimedTnt tnt -> tnt(tnt.getPersistentData());
            case null, default -> new Attack(null, causedByTrap(level, target, source));
        };
    }

    @SuppressWarnings("deprecation") // Match the exact support cell that Entity.move passed to the block.
    static boolean causedByTrap(ServerLevel level, Entity target, DamageSource source) {
        var direct = source.getDirectEntity();
        if (direct instanceof FallingBlockEntity block) return BaseConstruction.marked(block);
        if (source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypes.STALAGMITE)) {
            var pos = target.getOnPosLegacy();
            var block = source.is(DamageTypes.HOT_FLOOR) ? Blocks.MAGMA_BLOCK : Blocks.POINTED_DRIPSTONE;
            return level.isLoaded(pos) && level.getBlockState(pos).is(block) && BaseConstruction.marked(level, pos);
        }
        return false;
    }
}
