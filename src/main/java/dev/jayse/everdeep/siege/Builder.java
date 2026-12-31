package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record Builder(UUID enemy, int supply) {
    public static final String BLOCK_ID = "everdeep:siege_support";
    private static final int MAX_SPAN = 3;
    static final int SUPPLY = 6;
    static final int BUILD_SECONDS = 1;

    Builder(UUID enemy) {
        this(enemy, SUPPLY);
    }

    public interface Ground {
        boolean support(Cell part);
        boolean clear(Cell part);
        boolean replaceable(Cell part);
        boolean place(Cell part);
    }

    public Optional<Route> plan(Approach way, Ground ground) {
        var start = way.start();
        if (!enemy.equals(way.mob().enemy()) || supply <= 0 || way.speed() <= 0
                || !ground.support(start.offset(0, -1, 0))) return Optional.empty();
        int dx = way.core().x() - start.x(), dz = way.core().z() - start.z();
        if (dx == 0 && dz == 0) return Optional.empty();
        boolean alongX = way.alongX();
        int x = alongX ? Integer.signum(dx) : 0;
        int z = alongX ? 0 : Integer.signum(dz);
        if (way.first() == null) return bridge(way, ground, x, z);
        return stairs(way, ground, x, z);
    }

    private Optional<Route> bridge(Approach way, Ground ground, int x, int z) {
        var blocks = new ArrayList<Cell>();
        var steps = new ArrayList<Cell>();
        var feet = way.start();
        for (int i = 0; i <= Math.min(supply, MAX_SPAN); i++) {
            feet = feet.offset(x, 0, z);
            if (!room(ground, way.start(), feet)) break;
            steps.add(feet);
            var floor = feet.offset(0, -1, 0);
            if (ground.support(floor)) {
                if (blocks.isEmpty()) break;
                return Optional.of(route(way, steps, blocks));
            }
            if (floor.isPartOfCore(way.core()) || !ground.replaceable(floor)) break;
            blocks.add(floor);
        }
        return Optional.empty();
    }

    private Optional<Route> stairs(Approach way, Ground ground, int x, int z) {
        var start = way.start();
        var wall = new Cell(way.first().x(), start.y(), way.first().z());
        var ahead = start.offset(x, 0, z);
        boolean adjacent = wall.equals(ahead);
        if (!adjacent && !wall.equals(ahead.offset(x, 0, z))) return Optional.empty();
        int height = 0;
        while (height <= Math.min(supply, MAX_SPAN) + 1 && ground.support(wall.offset(0, height, 0))) height++;
        if (height < 2 || height - 1 > Math.min(supply, MAX_SPAN)) return Optional.empty();
        // Two blocks away, step straight up when possible. At the foot of the wall
        // ascend alongside it and turn onto the top instead of enclosing the mob.
        if (!adjacent && height == 2) {
            return climb(way, ground, start, x, z, height, wall);
        }
        if (!adjacent && (!ground.support(ahead.offset(0, -1, 0)) || !room(ground, start, ahead))) return Optional.empty();
        var base = adjacent ? start : ahead;
        Route best = null;
        for (int side : new int[]{-1, 1}) {
            int sx = z * side, sz = x * side;
            var top = wall.offset(sx * (height - 1), 0, sz * (height - 1));
            var path = climb(way, ground, base, sx, sz, height, top).orElse(null);
            if (path != null && (best == null || path.walkingSeconds() < best.walkingSeconds())) best = path;
        }
        return Optional.ofNullable(best);
    }

    private static Optional<Route> climb(Approach way, Ground ground, Cell base, int dx, int dz, int height, Cell wall) {
        var blocks = new ArrayList<Cell>();
        var steps = new ArrayList<Cell>();
        if (!base.equals(way.start())) steps.add(base);
        for (int i = 1; i < height; i++) {
            var block = base.offset(i * dx, i - 1, i * dz);
            var feet = block.offset(0, 1, 0);
            if (block.isPartOfCore(way.core()) || !ground.replaceable(block)
                    || !room(ground, steps.isEmpty() ? base : steps.getLast(), feet)) return Optional.empty();
            blocks.add(block);
            steps.add(feet);
        }
        var top = wall.offset(0, height, 0);
        if (!ground.support(top.offset(0, -1, 0)) || !room(ground, steps.getLast(), top)) return Optional.empty();
        steps.add(top);
        return Optional.of(route(way, steps, blocks));
    }

    public static boolean room(Ground ground, Cell from, Cell feet) {
        return ground.clear(feet) && ground.clear(feet.offset(0, 1, 0))
                && (feet.y() <= from.y() || ground.clear(from.offset(0, 2, 0)));
    }

    private static Route route(Approach way, List<Cell> steps, List<Cell> blocks) {
        double length = 0;
        var last = way.start();
        for (var step : steps) {
            length += Approach.distance(last, step);
            last = step;
        }
        return new Route(steps, List.of(), (length + Approach.distance(last, way.core())) / way.speed(), blocks);
    }
}
