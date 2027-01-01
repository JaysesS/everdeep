package dev.jayse.everdeep.server;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class PickaxeProgress {
    static PickaxeProgress start(SiegeData data, UUID player, float rate, BooleanSupplier reset) {
        return data.readable() ? data.mining.start(player, rate, reset) : null;
    }

    // The game mode takes only the delayed sample while two hits overlap.
    public static void beforeTick(boolean current, boolean delayed, Runnable refresh, Runnable sampleCurrent) {
        if (current || delayed) refresh.run();
        if (current && delayed) sampleCurrent.run();
    }

    public record Swing(ResourceKey<Level> dimension, BlockPos pos, Block block, PickaxeProgress progress) {
        public static Swing start(ServerPlayer player, BlockPos pos, BlockState state, float first, boolean wearing) {
            var tool = player.getMainHandItem();
            if (!tool.is(ItemTags.PICKAXES)) return null;
            var progress = PickaxeProgress.start(SiegeData.get(player.server), player.getUUID(), first,
                    () -> tool.shouldCauseBlockBreakReset(player.getMainHandItem()));
            if (progress == null) return null;
            progress.trackRing(wearing);
            return new Swing(player.level().dimension(), pos.immutable(), state.getBlock(), progress);
        }

        public float rate(ServerPlayer player, BlockPos target, BlockState state, int elapsed, float current) {
            if (!pos.equals(target) || block != state.getBlock() || dimension != player.level().dimension()) return current;
            return progress.rate(elapsed, current, MiningSpeed.percent(player));
        }

        public void whileDelayed(ServerPlayer player, int elapsed) {
            var level = player.level();
            if (dimension != level.dimension() || !level.isLoaded(pos)) return;
            var state = level.getBlockState(pos);
            if (state.getBlock() != block) return;
            progress.whileDelayed(elapsed, () -> state.getDestroyProgress(player, level, pos),
                    () -> MiningSpeed.percent(player));
        }
    }

    private final int initial;
    private final BooleanSupplier reset;
    private final BooleanSupplier woreRing;
    private int ticks = 1;
    private double work;
    private boolean changed;
    private boolean interrupted;
    private boolean usedRing;

    PickaxeProgress(float first, int percent) {
        this(first, percent, () -> false);
    }

    PickaxeProgress(float first, int percent, BooleanSupplier reset) {
        this(first, percent, reset, () -> false);
    }

    PickaxeProgress(float first, int percent, BooleanSupplier reset, BooleanSupplier woreRing) {
        initial = percent;
        usedRing = percent > 0;
        work = first;
        this.reset = reset;
        this.woreRing = woreRing;
    }

    // Keep tool attributes current until the hit ends even if the last ring has just been removed.
    boolean trackRing(boolean wearing) {
        usedRing = usedRing || wearing || woreRing.getAsBoolean();
        return usedRing;
    }

    void whileDelayed(int elapsed, Supplier<Float> rate, IntSupplier bonus) {
        if (checkInterruption() || elapsed < ticks) return;
        record(elapsed, rate.get(), bonus.getAsInt());
    }

    private boolean checkInterruption() {
        // A new START gets a new swing. Returning to the original tool cannot resume this one.
        if (!interrupted && reset.getAsBoolean()) interrupted = true;
        return interrupted;
    }

    // Both vanilla checks multiply by elapsed + 1. STOP can repeat a tick already counted.
    float rate(int elapsed, float current, int percent) {
        if (checkInterruption()) return current;
        record(elapsed, current, percent);
        return changed ? (float) (work / ticks) : current;
    }

    private void record(int elapsed, float current, int percent) {
        int total = elapsed + 1;
        if (total > ticks) {
            work += (double) current * (total - ticks);
            ticks = total;
        }
        if (percent != initial) changed = true;
    }
}
