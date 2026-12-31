package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Cell;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

final class ArcherPath {
    private final WalkNodeEvaluator walk = new WalkNodeEvaluator();
    private final Map<Cell, Node> positions = new HashMap<>();
    private final Node[] neighbors = new Node[8];

    boolean follow(Mob archer, Assault.Aim target, Predicate<Cell> clear) {
        if (!archer.onGround()) return false;
        int range = (int) archer.getAttributeValue(Attributes.FOLLOW_RANGE);
        var origin = archer.blockPosition();
        int extent = range + 2;
        var region = new PathNavigationRegion(archer.level(), origin.offset(-extent, -extent, -extent),
                origin.offset(extent, extent, extent));
        walk.setCanPassDoors(true);
        walk.prepare(region, archer);
        try {
            var route = target.firingPath(position(walk.getStart()), range, this::steps,
                    feet -> WalkNodeEvaluator.getFloorLevel(archer.level(), SiegeData.pos(feet)), clear);
            if (route.isEmpty()) return false;
            WaveAssault.stop(archer.getNavigation());
            var destination = SiegeData.pos(route.getLast());
            if (route.size() == 1) {
                // A corner can hide the target from one edge of the current cell.
                archer.getMoveControl().setWantedPosition(destination.getX() + 0.5, destination.getY(),
                        destination.getZ() + 0.5, 1);
                return true;
            }
            var nodes = new ArrayList<Node>(route.size());
            for (var cell : route) nodes.add(positions.get(cell));
            return archer.getNavigation().moveTo(new Path(nodes, destination, true), 1);
        } finally {
            walk.done();
        }
    }

    private List<Cell> steps(Cell from) {
        int count = walk.getNeighbors(neighbors, positions.get(from));
        var cells = new ArrayList<Cell>(count);
        for (int i = 0; i < count; i++) cells.add(position(neighbors[i]));
        return cells;
    }

    private Cell position(Node node) {
        var cell = new Cell(node.x, node.y, node.z);
        positions.put(cell, node);
        return cell;
    }
}
