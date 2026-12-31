package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.Breach;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;

interface WallBlocks {
    record Support(Class<? extends Block> type, boolean survives, boolean freeBelow, Direction tip,
                   int distance, boolean grounded) {
        boolean scaffold() {
            return ScaffoldingBlock.class.isAssignableFrom(type);
        }

        boolean falling() {
            if (PointedDripstoneBlock.class.isAssignableFrom(type)) return tip == Direction.DOWN && !survives;
            return freeBelow && (FallingBlock.class.isAssignableFrom(type) || BrushableBlock.class.isAssignableFrom(type));
        }
    }

    Breach.Block material(BlockPos pos);
    boolean isScaffold(BlockPos pos);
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

        public boolean isScaffold(BlockPos pos) {
            return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof ScaffoldingBlock;
        }

        public Support support(BlockPos pos) {
            if (!level.isLoaded(pos)) return null;
            var state = level.getBlockState(pos);
            // Torches detach synchronously in updateShape. Only it needs to read their mount.
            if (state.getBlock() instanceof BaseTorchBlock) return null;
            if (state.isAir() || state.getBlock() instanceof CoreBlock || state.getDestroySpeed(level, pos) < 0) return null;
            var below = level.getBlockState(pos.below());
            boolean scaffold = state.getBlock() instanceof ScaffoldingBlock;
            return new Support(state.getBlock().getClass(), !scaffold && state.canSurvive(level, pos),
                    FallingBlock.isFree(below), state.getBlock() instanceof PointedDripstoneBlock
                            ? state.getValue(PointedDripstoneBlock.TIP_DIRECTION) : null,
                    scaffold ? state.getValue(ScaffoldingBlock.DISTANCE) : 0,
                    scaffold && !(below.getBlock() instanceof ScaffoldingBlock)
                            && below.isFaceSturdy(level, pos.below(), Direction.UP));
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
