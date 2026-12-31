package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Approach;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Route;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;

final class AssaultPath {
    private final WalkNodeEvaluator walk = new WalkNodeEvaluator();
    private final Map<Cell, Node> positions = new HashMap<>();
    private final Node[] neighbors = new Node[8];

    private PathNavigationRegion prepare(Mob mob, int range) {
        var origin = mob.blockPosition();
        int extent = range + 2;
        var region = new PathNavigationRegion(mob.level(), origin.offset(-extent, -extent, -extent),
                origin.offset(extent, extent, extent));
        walk.setCanPassDoors(true);
        walk.prepare(region, mob);
        return region;
    }

    boolean takePosition(Mob archer, Assault.Aim target, Predicate<Cell> clear) {
        if (!archer.onGround()) return false;
        int range = (int) archer.getAttributeValue(Attributes.FOLLOW_RANGE);
        prepare(archer, range);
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
            return archer.getNavigation().moveTo(path(route), 1);
        } finally {
            walk.done();
        }
    }

    Route.Options survey(Mob mob, Assault.Aim aim, Cell first, Breach.Trace trace, Predicate<Cell> visible) {
        var region = prepare(mob, Assault.DETECTION_RADIUS);
        try {
            var start = position(walk.getStart());
            double speed = mob.getAttributeValue(Attributes.MOVEMENT_SPEED) * 20;
            var approach = new Approach(aim.attacker(), aim.center(), start, first, speed);
            return approach.survey(new Approach.Ground() {
                public List<Cell> steps(Cell from) {
                    return AssaultPath.this.steps(from);
                }

                public List<Cell> barriers(Cell from, Cell ahead) {
                    Cell contact = null;
                    if (from.equals(start)) {
                        contact = ahead.equals(first) ? first
                                : approach.sideContact(ahead, mob.getBbWidth(), mob.getBbHeight(), trace).orElse(null);
                        if (contact == null) return List.of();
                    }
                    double floor = from.equals(start) ? mob.getY() : WalkNodeEvaluator.getFloorLevel(region, SiegeData.pos(from));
                    var area = crossing(ahead, approach.alongX(), floor, mob.getBbWidth(), mob.getBbHeight());
                    var collisions = new BlockCollisions<>(region, mob, area, false, (pos, shape) -> pos.immutable());
                    return parts(contact == null ? null : SiegeData.pos(contact), () -> collisions, pos -> {
                        var block = region.getBlockState(pos);
                        return block.getBlock() instanceof DoorBlock && block.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                                ? pos.below() : pos;
                    });
                }
            }, visible);
        } finally {
            walk.done();
        }
    }

    // Both halves of a door disappear together. Still hit the half actually in reach.
    static List<Cell> parts(BlockPos contact, Iterable<BlockPos> collisions, Function<BlockPos, BlockPos> base) {
        var obstacles = new LinkedHashMap<BlockPos, Cell>();
        if (contact != null) obstacles.put(base.apply(contact), SiegeData.cell(contact));
        for (var pos : collisions) obstacles.putIfAbsent(base.apply(pos), SiegeData.cell(pos));
        return List.copyOf(obstacles.values());
    }

    static AABB crossing(Cell ahead, boolean alongX, double floor, double width, double height) {
        double center = (int) (width + 1) * 0.5;
        double min = center - width / 2;
        double max = center + width / 2;
        return new AABB(ahead.x() + (alongX ? 0 : min), floor, ahead.z() + (alongX ? min : 0),
                ahead.x() + (alongX ? 1 : max), floor + height, ahead.z() + (alongX ? max : 1));
    }

    void follow(PathNavigation navigation, UUID id, Route route, Consumer<Breach.Blow> hit) {
        WaveAssault.stop(navigation);
        if (route.steps().isEmpty()) route.blow(id).ifPresent(hit);
        else navigation.moveTo(path(route.steps()), 1);
    }

    private Path path(List<Cell> steps) {
        var nodes = new ArrayList<Node>(steps.size());
        for (var cell : steps) nodes.add(positions.get(cell));
        return new Path(nodes, SiegeData.pos(steps.getLast()), true);
    }

    private List<Cell> steps(Cell from) {
        int count = walk.getNeighbors(neighbors, positions.get(from));
        var cells = new ArrayList<Cell>(count);
        for (int i = 0; i < count; i++) cells.add(position(neighbors[i]));
        return cells;
    }

    Cell position(Node node) {
        var cell = new Cell(node.x, node.y, node.z);
        positions.put(cell, node);
        return cell;
    }
}
