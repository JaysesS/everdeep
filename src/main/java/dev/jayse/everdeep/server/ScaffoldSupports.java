package dev.jayse.everdeep.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.ScaffoldingBlock;

// DISTANCE can be several neighbor ticks behind a player's actions.
record ScaffoldSupports(WallBlocks blocks) {
    Map<BlockPos, Integer> above(BlockPos removed) {
        var start = scaffold(removed) ? removed : removed.above();
        if (!scaffold(start)) return Map.of();
        var affected = reach(Set.of(start), Direction.UP);
        return distances(affected.keySet());
    }

    Map<BlockPos, Integer> distances(Set<BlockPos> affected) {
        var sources = reach(affected, Direction.DOWN);
        sources.keySet().removeIf(pos -> !blocks.support(pos).grounded());
        var distances = reach(sources.keySet(), Direction.UP);
        distances.keySet().retainAll(affected);
        return distances;
    }

    // Each horizontal step consumes one of the six blocks of overhang. Vertical steps are free.
    private Map<BlockPos, Integer> reach(Set<BlockPos> starts, Direction vertical) {
        var distance = new HashMap<BlockPos, Integer>();
        var pending = new ArrayDeque<BlockPos>();
        for (var start : starts) {
            if (!scaffold(start)) continue;
            pending.add(start);
            distance.put(start, 0);
        }
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            int cost = distance.get(pos);
            var next = pos.relative(vertical);
            if (cost < distance.getOrDefault(next, Integer.MAX_VALUE) && scaffold(next)) {
                distance.put(next, cost);
                pending.addFirst(next);
            }
            if (cost + 1 >= ScaffoldingBlock.STABILITY_MAX_DISTANCE) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                next = pos.relative(side);
                if (cost + 1 < distance.getOrDefault(next, Integer.MAX_VALUE) && scaffold(next)) {
                    distance.put(next, cost + 1);
                    pending.addLast(next);
                }
            }
        }
        return distance;
    }

    private boolean scaffold(BlockPos pos) {
        var state = blocks.support(pos);
        return state != null && state.scaffold();
    }
}
