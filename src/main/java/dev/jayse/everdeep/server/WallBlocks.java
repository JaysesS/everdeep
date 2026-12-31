package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.Breach;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;

interface WallBlocks {
    record Support(boolean survives, boolean falling, int distance, int requiredDistance) {}

    Breach.Block material(BlockPos pos);
    Support support(BlockPos pos);
    void fall(BlockPos pos);
    void setDistance(BlockPos pos, int distance);

    record Loaded(ServerLevel level) implements WallBlocks {
        static boolean falls(Class<? extends Block> type, boolean freeBelow, Direction tip, boolean survives) {
            if (PointedDripstoneBlock.class.isAssignableFrom(type)) return tip == Direction.DOWN && !survives;
            return freeBelow && (FallingBlock.class.isAssignableFrom(type) || BrushableBlock.class.isAssignableFrom(type));
        }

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
            boolean survives = state.canSurvive(level, pos);
            Direction tip = state.getBlock() instanceof PointedDripstoneBlock
                    ? state.getValue(PointedDripstoneBlock.TIP_DIRECTION) : null;
            boolean falling = falls(state.getBlock().getClass(), FallingBlock.isFree(level.getBlockState(pos.below())), tip, survives);
            boolean scaffold = state.getBlock() instanceof ScaffoldingBlock;
            return new Support(survives, falling,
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
