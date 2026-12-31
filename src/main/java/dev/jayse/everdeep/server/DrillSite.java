package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.DrillRelocation;
import dev.jayse.everdeep.siege.DrillRelocation.Bounds;
import dev.jayse.everdeep.siege.DrillRelocation.Surface;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

record DrillSite(ServerLevel level, SiegeData data) implements DrillRelocation.Site {
    @Override public Bounds bounds() {
        var border = level.getWorldBorder();
        return new Bounds((int) Math.ceil(border.getMinX()), (int) Math.ceil(border.getMaxX()) - 1,
                (int) Math.ceil(border.getMinZ()), (int) Math.ceil(border.getMaxZ()) - 1);
    }

    @Override public Surface surface(int x, int z) {
        var column = new Cell(x, 0, z);
        if (!AutoDrillBlock.holdChunks(level, column, column)) return Surface.LOADING;
        var pos = SafeTravel.top(level, SiegeData.pos(column), Heightmap.Types.MOTION_BLOCKING);
        if (!canPlace(pos)) return Surface.BLOCKED;
        return new Surface(SiegeData.cell(pos), false);
    }

    private boolean canPlace(BlockPos pos) {
        var below = pos.below();
        if (!level.isInWorldBounds(pos) || !level.isInWorldBounds(below)
                || !level.getWorldBorder().isWithinBounds(pos)) return false;
        var floor = level.getBlockState(below);
        var space = level.getBlockState(pos);
        return floor.getFluidState().isEmpty() && floor.isFaceSturdy(level, below, Direction.UP)
                && space.getFluidState().isEmpty() && !space.hasBlockEntity() && space.canBeReplaced();
    }

    @Override public void checkpoint() {
        data.checkpoint(level.getServer());
    }

    @Override public boolean ensureDrill(Cell target) {
        if (!AutoDrillBlock.holdChunks(level, target, target)) return false;
        var pos = SiegeData.pos(target);
        var block = Everdeep.AUTO_DRILL.get();
        if (level.getBlockState(pos).is(block)) return true;
        if (!canPlace(pos)) return false;
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return level.getBlockState(pos).is(block);
    }
}
