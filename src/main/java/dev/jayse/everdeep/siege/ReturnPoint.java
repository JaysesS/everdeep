package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public record ReturnPoint(Siege.Dimension dimension, Cell feet) {
    enum Route {
        MINE_EXIT(8), OBSERVER(16);

        final int radius;

        Route(int radius) {
            this.radius = radius;
        }
    }

    public record Surface(ReturnPoint point, boolean loading) {}

    public record Landing(boolean sturdyBelow, double height, boolean loaded, boolean occupied) {
        public static final Landing BLOCKED = new Landing(false, 0, true, false);

        public boolean possible() {
            return sturdyBelow && height == 0 && !occupied;
        }

        public boolean ready() {
            return possible() && loaded;
        }
    }

    static ReturnPoint choose(ReturnPoint personal, Cell shared, Predicate<ReturnPoint> safe,
                              Supplier<ReturnPoint> fallback) {
        if (personal != null && personal.dimension != Siege.Dimension.MINING
                && personal.dimension != Siege.Dimension.OTHER && safe.test(personal)) return personal;
        var nearest = near(Siege.Dimension.OVERWORLD, shared, safe);
        return nearest == null ? fallback.get() : nearest;
    }

    static ReturnPoint required(Cell origin, Cell shared, Route route, Function<ReturnPoint, Landing> inspect,
                                Function<Cell, Surface> surface, BooleanSupplier valid) {
        for (var start : origin.equals(shared) ? List.of(origin) : List.of(origin, shared)) {
            if (start.equals(origin) || route == Route.MINE_EXIT) {
                var nearest = near(Siege.Dimension.OVERWORLD, start, route.radius, p -> inspect.apply(p).possible());
                if (!valid.getAsBoolean()) return null;
                if (nearest != null) return nearest;
            }
            var backup = surface.apply(start);
            if (backup.loading() || !valid.getAsBoolean()) return null;
            if (backup.point() != null) return backup.point();
        }
        return null;
    }

    static ReturnPoint near(Siege.Dimension dimension, Cell shared, Predicate<ReturnPoint> safe) {
        return near(dimension, shared, 8, safe);
    }

    private static ReturnPoint near(Siege.Dimension dimension, Cell shared, int limit, Predicate<ReturnPoint> safe) {
        ReturnPoint nearest = null;
        int best = Integer.MAX_VALUE;
        for (int r = 0; r <= limit && r * r < best; r++) {
            for (int x = -r; x <= r; x++) {
                for (int y = -r; y <= r; y++) {
                    for (int z = -r; z <= r; z++) {
                        if (Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.abs(z)) != r) continue;
                        int distance = x * x + y * y + z * z;
                        if (distance >= best) continue;
                        var feet = new Cell(shared.x() + x, shared.y() + y, shared.z() + z);
                        var point = new ReturnPoint(dimension, feet);
                        if (safe.test(point)) {
                            nearest = point;
                            best = distance;
                        }
                    }
                }
            }
        }
        return nearest;
    }
}
