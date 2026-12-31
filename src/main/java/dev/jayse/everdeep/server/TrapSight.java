package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Traps;
import dev.jayse.everdeep.siege.Wave;
import java.util.HashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

record TrapSight(Function<BlockPos, Block> world, BiFunction<Vec3, Vec3, BlockHitResult> ray) {
    record Block(Class<?> type, boolean attached, boolean disarmed, Supplier<VoxelShape> shape) {
        static Block read(Level level, BlockPos pos) {
            var state = level.getBlockState(pos);
            if (state.isAir()) return null;
            return new Block(state.getBlock().getClass(), state.getOptionalValue(TripWireBlock.ATTACHED).orElse(false),
                    state.getOptionalValue(TripWireBlock.DISARMED).orElse(false), () -> state.getShape(level, pos));
        }

        boolean active() {
            return BasePressurePlateBlock.class.isAssignableFrom(type)
                    || TripWireBlock.class.isAssignableFrom(type) && attached && !disarmed;
        }
    }

    Traps observe(Wave.Enemy enemy, Vec3 eye) {
        var seen = new HashMap<BlockPos, Boolean>();
        return Traps.forEnemy(enemy, feet -> {
            var pos = SiegeData.pos(feet);
            return seen.computeIfAbsent(pos, p -> visible(eye, p))
                    || seen.computeIfAbsent(pos.above(), p -> visible(eye, p));
        });
    }

    private boolean visible(Vec3 eye, BlockPos pos) {
        var block = world.apply(pos);
        if (block == null || !block.active()) return false;
        var shape = block.shape.get();
        if (shape.isEmpty()) return false;
        var target = shape.bounds().move(pos).getCenter();
        return ray.apply(eye, target).getType() == HitResult.Type.MISS;
    }
}
