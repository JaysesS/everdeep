package dev.jayse.everdeep.server;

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
import net.minecraft.world.level.block.Blocks;

public final class TrapDamage {
    private static final String TRAP = "everdeep_trap";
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

    static void launched(ServerLevel level, Entity entity) {
        if (!(entity instanceof Projectile || entity instanceof PrimedTnt)) return;
        if (entity instanceof PrimedTnt && level.isLoaded(entity.blockPosition())
                && level.getBlockState(entity.blockPosition()).is(Blocks.TNT)
                && BaseConstruction.marked(level, entity.blockPosition())) {
            entity.getPersistentData().putBoolean(TRAP, true);
        } else if (DISPENSER.get() != null) {
            markLaunch(level, entity.blockPosition(), pos -> BaseConstruction.marked(level, pos), entity.getPersistentData());
        }
    }

    static void markLaunch(ServerLevel level, BlockPos launch, Predicate<BlockPos> marked, CompoundTag saved) {
        var source = DISPENSER.get();
        if (source != null && source.level() == level && source.pos().distManhattan(launch) <= 1
                && marked.test(source.pos())) saved.putBoolean(TRAP, true);
    }

    static boolean launchedByTeam(CompoundTag saved) {
        return saved.getBoolean(TRAP);
    }

    @SuppressWarnings("deprecation") // Match the exact support cell that Entity.move passed to the block.
    static boolean causedByTrap(ServerLevel level, Entity target, DamageSource source) {
        var direct = source.getDirectEntity();
        if (direct instanceof FallingBlockEntity block) return BaseConstruction.marked(block);
        if (direct instanceof Projectile || direct instanceof PrimedTnt) {
            return launchedByTeam(direct.getPersistentData());
        }
        if (source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypes.STALAGMITE)) {
            var pos = target.getOnPosLegacy();
            var block = source.is(DamageTypes.HOT_FLOOR) ? Blocks.MAGMA_BLOCK : Blocks.POINTED_DRIPSTONE;
            return level.isLoaded(pos) && level.getBlockState(pos).is(block) && BaseConstruction.marked(level, pos);
        }
        return false;
    }
}
