package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.Breach;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;

interface WallBlocks {
    record Support(boolean survives, boolean falling, int distance, int requiredDistance) {}

    Breach.Block material(BlockPos pos);
    Support support(BlockPos pos);
    void fall(BlockPos pos);
    void setDistance(BlockPos pos, int distance);

    record Loaded(ServerLevel level) implements WallBlocks {
        public Breach.Block material(BlockPos pos) {
            var state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof CoreBlock) return null;
            return Breach.Block.of(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                    state.getDestroySpeed(level, pos));
        }

        public Support support(BlockPos pos) {
            if (!level.isLoaded(pos)) return null;
            var state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof CoreBlock || state.getDestroySpeed(level, pos) < 0) return null;
            boolean falls = state.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()));
            boolean scaffold = state.getBlock() instanceof ScaffoldingBlock;
            return new Support(state.canSurvive(level, pos), falls,
                    scaffold ? state.getValue(ScaffoldingBlock.DISTANCE) : 0,
                    scaffold ? ScaffoldingBlock.getDistance(level, pos) : 0);
        }

        public void fall(BlockPos pos) {
            // Use the block's own falling behavior, including the damage of an anvil.
            level.getBlockState(pos).tick(level, pos, level.random);
        }

        public void setDistance(BlockPos pos, int distance) {
            level.setBlock(pos, level.getBlockState(pos).setValue(ScaffoldingBlock.DISTANCE, distance), Block.UPDATE_ALL);
        }
    }
}
