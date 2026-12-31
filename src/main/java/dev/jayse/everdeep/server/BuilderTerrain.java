package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Builder;
import dev.jayse.everdeep.siege.Cell;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;

record BuilderTerrain(ServerLevel level) implements Builder.Ground {
    private boolean available(BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.isLoaded(pos);
    }

    @Override
    public boolean support(Cell part) {
        var pos = SiegeData.pos(part);
        return available(pos) && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    @Override
    public boolean clear(Cell part) {
        var pos = SiegeData.pos(part);
        return available(pos) && level.getFluidState(pos).isEmpty() && level.noCollision(new AABB(pos));
    }

    @Override
    public boolean replaceable(Cell part) {
        var pos = SiegeData.pos(part);
        if (!available(pos)) return false;
        var state = level.getBlockState(pos);
        return (state.isAir() || state.getBlock() instanceof LiquidBlock)
                && level.isUnobstructed(null, Shapes.create(new AABB(pos)));
    }

    @Override
    public boolean place(Cell part) {
        var pos = SiegeData.pos(part);
        var block = Everdeep.SIEGE_SUPPORT.get();
        return level.setBlockAndUpdate(pos, block.defaultBlockState()) && level.getBlockState(pos).is(block);
    }
}
