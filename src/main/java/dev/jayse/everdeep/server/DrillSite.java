package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.DrillRelocation;
import dev.jayse.everdeep.siege.DrillRelocation.Bounds;
import dev.jayse.everdeep.siege.DrillRelocation.Installation;
import dev.jayse.everdeep.siege.DrillRelocation.Place;
import dev.jayse.everdeep.siege.DrillRelocation.Surface;
import dev.jayse.everdeep.siege.DrillRelocation.Unavailable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

record DrillSite(ServerLevel level, SiegeData data) implements DrillRelocation.Site {
    @Override public Bounds bounds() {
        var border = level.getWorldBorder();
        return new Bounds((int) Math.ceil(border.getMinX()), (int) Math.ceil(border.getMaxX()) - 1,
                (int) Math.ceil(border.getMinZ()), (int) Math.ceil(border.getMaxZ()) - 1);
    }

    @Override public Surface surface(int x, int z) {
        var column = new Cell(x, 0, z);
        if (!AutoDrillBlock.holdChunks(level, column, column)) return Unavailable.LOADING;
        var pos = SafeTravel.top(level, SiegeData.pos(column), Heightmap.Types.MOTION_BLOCKING);
        return surface(level, pos);
    }

    Surface surface(BlockGetter blocks, BlockPos pos) {
        if (!canPlace(blocks, pos)) return Unavailable.BLOCKED;
        return new Place(SiegeData.cell(pos));
    }

    private boolean supported(BlockGetter blocks, BlockPos pos) {
        var below = pos.below();
        if (!level.isInWorldBounds(pos) || !level.isInWorldBounds(below)
                || !level.getWorldBorder().isWithinBounds(pos)) return false;
        var floor = blocks.getBlockState(below);
        return floor.getFluidState().isEmpty() && floor.isFaceSturdy(level, below, Direction.UP);
    }

    private boolean canPlace(BlockGetter blocks, BlockPos pos) {
        if (!supported(blocks, pos)) return false;
        var space = blocks.getBlockState(pos);
        return space.getFluidState().isEmpty() && !space.hasBlockEntity() && space.canBeReplaced();
    }

    @Override public void checkpoint(boolean revised) {
        // Flush removals before a new plan can forget the old positions.
        if (revised) level.save(null, true, false);
        data.checkpoint(level.getServer());
    }

    @Override public Installation ensureDrill(Cell target) {
        if (!AutoDrillBlock.holdChunks(level, target, target)) return Installation.WAITING;
        var pos = SiegeData.pos(target);
        var block = Everdeep.AUTO_DRILL.get();
        if (level.getBlockState(pos).is(block)) {
            if (supported(level, pos)) return Installation.INSTALLED;
            return clearDrill(target) ? Installation.UNSUITABLE : Installation.REMOVAL_REFUSED;
        }
        if (!canPlace(level, pos)) return Installation.UNSUITABLE;
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return level.getBlockState(pos).is(block) ? Installation.INSTALLED : Installation.WAITING;
    }

    @Override public boolean clearDrill(Cell target) {
        var pos = SiegeData.pos(target);
        var block = Everdeep.AUTO_DRILL.get();
        if (!level.getBlockState(pos).is(block)) return true;
        level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        return !level.getBlockState(pos).is(block);
    }
}
