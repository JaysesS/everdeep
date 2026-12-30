package dev.jayse.everdeep.siege;

import java.util.function.Predicate;
import java.util.function.Supplier;

public record ReturnPoint(Siege.Dimension dimension, Cell feet) {
    static ReturnPoint choose(ReturnPoint personal, Cell shared, Predicate<ReturnPoint> safe,
                              Supplier<ReturnPoint> fallback) {
        if (personal != null && personal.dimension != Siege.Dimension.MINING
                && personal.dimension != Siege.Dimension.OTHER && safe.test(personal)) return personal;
        ReturnPoint nearest = null;
        int best = Integer.MAX_VALUE;
        for (int r = 0; r <= 8 && r * r < best; r++) {
            for (int x = -r; x <= r; x++) {
                for (int y = -r; y <= r; y++) {
                    for (int z = -r; z <= r; z++) {
                        if (Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.abs(z)) != r) continue;
                        int distance = x * x + y * y + z * z;
                        if (distance >= best) continue;
                        var feet = new Cell(shared.x() + x, shared.y() + y, shared.z() + z);
                        var point = new ReturnPoint(Siege.Dimension.OVERWORLD, feet);
                        if (safe.test(point)) {
                            nearest = point;
                            best = distance;
                        }
                    }
                }
            }
        }
        return nearest == null ? fallback.get() : nearest;
    }
}
