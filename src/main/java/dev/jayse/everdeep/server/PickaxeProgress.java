package dev.jayse.everdeep.server;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class PickaxeProgress {
    public record Swing(ResourceKey<Level> dimension, BlockPos pos, Block block, ItemStack tool, PickaxeProgress progress) {
        public static Swing start(ServerPlayer player, BlockPos pos, BlockState state, float first) {
            var tool = player.getMainHandItem();
            if (!tool.is(ItemTags.PICKAXES)) return null;
            return new Swing(player.level().dimension(), pos.immutable(), state.getBlock(), tool,
                    new PickaxeProgress(first, MiningSpeed.percent(player)));
        }

        public float rate(ServerPlayer player, BlockPos target, BlockState state, int elapsed, float current) {
            if (!pos.equals(target) || block != state.getBlock() || dimension != player.level().dimension()
                    || tool != player.getMainHandItem()) return current;
            return progress.rate(elapsed, current, MiningSpeed.percent(player));
        }
    }

    private final int initial;
    private int ticks = 1;
    private double work;
    private boolean changed;

    PickaxeProgress(float first, int percent) {
        initial = percent;
        work = first;
    }

    // Both vanilla checks multiply by elapsed + 1. STOP can repeat a tick already counted.
    float rate(int elapsed, float current, int percent) {
        int total = elapsed + 1;
        if (total > ticks) {
            work += (double) current * (total - ticks);
            ticks = total;
        }
        if (percent != initial) changed = true;
        return changed ? (float) (work / ticks) : current;
    }
}
