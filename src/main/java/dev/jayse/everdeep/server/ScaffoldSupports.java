package dev.jayse.everdeep.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.ScaffoldingBlock;

// DISTANCE can be several neighbor ticks behind a player's actions.
record ScaffoldSupports(WallBlocks blocks) {
    // Removing even the last block of a span schedules an update in the next span.
    // Find the connected scaffolding, independently of any one support's overhang.
    Set<BlockPos> supportedAround(BlockPos removed) {
        var connected = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        pending.add(removed);
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            for (var side : Direction.values()) {
                var next = pos.relative(side);
                if (connected.contains(next)) continue;
                var state = blocks.support(next);
                if (state != null && state.scaffold()) {
                    connected.add(next);
                    pending.add(next);
                }
            }
        }
        return distances(connected).keySet();
    }

    // Only scaffolds with a real support before the breach can lose it because of the breach.
    Map<BlockPos, Integer> distances(Set<BlockPos> candidates) {
        var scaffolds = new HashSet<BlockPos>();
        var distance = new HashMap<BlockPos, Integer>();
        var pending = new ArrayDeque<BlockPos>();
        for (var pos : candidates) {
            var state = blocks.support(pos);
            if (state == null || !state.scaffold()) continue;
            scaffolds.add(pos);
            if (state.grounded()) {
                distance.put(pos, 0);
                pending.add(pos);
            }
        }
        // Each horizontal step consumes one of the six blocks of overhang. Vertical steps are free.
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            int cost = distance.get(pos);
            var next = pos.above();
            if (scaffolds.contains(next) && cost < distance.getOrDefault(next, Integer.MAX_VALUE)) {
                distance.put(next, cost);
                pending.addFirst(next);
            }
            if (cost + 1 >= ScaffoldingBlock.STABILITY_MAX_DISTANCE) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                next = pos.relative(side);
                if (scaffolds.contains(next) && cost + 1 < distance.getOrDefault(next, Integer.MAX_VALUE)) {
                    distance.put(next, cost + 1);
                    pending.addLast(next);
                }
            }
        }
        return distance;
    }
}
