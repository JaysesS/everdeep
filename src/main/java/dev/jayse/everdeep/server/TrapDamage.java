package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.ProjectileAccess;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.extensions.IEntityExtension;

public final class TrapDamage {
    private static final String TRAP = "everdeep_trap";
    private static final String IGNITER = "everdeep_igniter";
    private static final String THROWER = "everdeep_thrower";
    private static final ThreadLocal<Chain> CHAIN = new ThreadLocal<>();
    private record Dispense(BlockSource source, boolean tntItem) {}
    private static final ThreadLocal<Dispense> DISPENSER = new ThreadLocal<>();

    public static float contact(Entity target, BlockPos pos, float amount) {
        if (!(target.level() instanceof ServerLevel level) || !target.getTags().contains(WaveAttack.WAVE)
                || !BaseConstruction.marked(level, pos)) return amount;
        return WaveAttack.incoming(level, target, amount, null, true);
    }

    // Vanilla creates both projectiles and primed TNT synchronously inside dispense().
    public static <T> T dispense(BlockSource source, boolean tntItem, Supplier<T> action) {
        var previous = DISPENSER.get();
        DISPENSER.set(new Dispense(source, tntItem));
        try {
            return action.get();
        } finally {
            if (previous == null) DISPENSER.remove();
            else DISPENSER.set(previous);
        }
    }

    record Attack(UUID attacker, boolean trap, boolean launched) {}

    static Attack direct(UUID attacker, boolean trap) {
        return new Attack(attacker, trap, false);
    }

    static Attack projectile(ProjectileAccess source, CompoundTag saved) {
        UUID owner = saved.hasUUID(THROWER) ? saved.getUUID(THROWER) : source.everdeep$ownerId();
        return new Attack(owner, saved.getBoolean(TRAP), true);
    }

    public static void spill(Projectile potion, Entity cloud) {
        spill(launchSource(potion), cloud.getPersistentData());
    }

    static void spill(Attack potion, CompoundTag saved) {
        if (potion.attacker() != null) saved.putUUID(THROWER, potion.attacker());
        if (potion.trap()) saved.putBoolean(TRAP, true);
    }

    static Attack tnt(CompoundTag saved) {
        return new Attack(saved.hasUUID(IGNITER) ? saved.getUUID(IGNITER) : null, saved.getBoolean(TRAP), true);
    }

    // onBlockExploded replaces TNT with air before wasExploded spawns its primed entity.
    private record Chain(ServerLevel level, BlockPos pos, boolean marked, UUID igniter) {}

    public static void explode(ServerLevel level, BlockPos pos, Explosion explosion, Runnable action) {
        var source = launchSource(explosion.getDirectSourceEntity());
        chain(level, pos, BaseConstruction.marked(level, pos), source == null ? null : source.attacker(), action);
    }

    public static void ignite(ServerLevel level, BlockPos pos, Projectile shot, Runnable action) {
        ignite(level, pos, BaseConstruction.marked(level, pos), launchSource(shot), action);
    }

    static void ignite(ServerLevel level, BlockPos pos, boolean marked, Attack source, Runnable action) {
        chain(level, pos, marked || source.trap(), source.attacker(), action);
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
        // A dispensed charge can occupy the same cell as a separate, unlit TNT block.
        var dispenser = dispenserAt(level, pos);
        if (dispenser != null && dispenser.tntItem) marked = false;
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
        var dispenser = dispenserAt(level, launch);
        if (dispenser != null && marked.test(dispenser.source.pos())) saved.putBoolean(TRAP, true);
    }

    private static Dispense dispenserAt(ServerLevel level, BlockPos launch) {
        var dispenser = DISPENSER.get();
        if (dispenser == null || dispenser.source.level() != level) return null;
        return dispenser.source.pos().distManhattan(launch) <= 1 ? dispenser : null;
    }

    static Attack source(ServerLevel level, Entity target, DamageSource source) {
        var launch = launchSource(source.getDirectEntity());
        if (launch != null) return launch;
        return direct(source.getEntity() instanceof ServerPlayer player ? player.getUUID() : null,
                causedByTrap(level, target, source));
    }

    static Attack launchSource(IEntityExtension direct) {
        return switch (direct) {
            case ProjectileAccess source -> projectile(source, direct.getPersistentData());
            case PrimedTnt tnt -> tnt(tnt.getPersistentData());
            case null, default -> null;
        };
    }

    @SuppressWarnings("deprecation") // Match the exact support cell that Entity.move passed to the block.
    private static boolean causedByTrap(ServerLevel level, Entity target, DamageSource source) {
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
