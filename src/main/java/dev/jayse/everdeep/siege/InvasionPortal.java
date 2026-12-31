package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.Wave.From;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

record InvasionPortal(From side, Cell feet) {
    private static final int DISTANCE = 48;
    private static final List<Column> APPROACHES = approaches();

    private record Column(int x, int z, From side) {
        Cell at(Cell center) {
            return new Cell(center.x() + x, center.y(), center.z() + z);
        }

        int distanceSquared(int dx, int dz) {
            return (x - dx) * (x - dx) + (z - dz) * (z - dz);
        }

        int fromTarget() {
            return distanceSquared(side.x * DISTANCE, side.z * DISTANCE);
        }
    }

    private static List<Column> approaches() {
        var columns = new ArrayList<Column>();
        for (var side : From.values()) {
            for (int forward = 1; forward <= Siege.DEFENCE_RADIUS; forward++) {
                for (int across = -forward; across <= forward; across++) {
                    if (side.x != 0 && Math.abs(across) == forward) continue;
                    int radiusSquared = forward * forward + across * across;
                    if (radiusSquared <= Siege.BASE_RADIUS * Siege.BASE_RADIUS
                            || radiusSquared > Siege.DEFENCE_RADIUS * Siege.DEFENCE_RADIUS) continue;
                    columns.add(new Column(side.x * forward - side.z * across,
                            side.z * forward + side.x * across, side));
                }
            }
        }
        columns.sort(Comparator.comparingInt(Column::fromTarget));
        return List.copyOf(columns);
    }

    static InvasionPortal plan(Cell center, Function<Cell, Cell> surface) {
        for (var column : APPROACHES) {
            var target = column.at(center);
            var side = column.side;
            if (center.z() < 0 && side.x == 0) {
                side = side == From.NORTH ? From.SOUTH : From.NORTH;
                target = new Cell(target.x(), target.y(), center.z() - column.z);
            }
            var feet = surface.apply(target);
            if (feet != null) return new InvasionPortal(side, feet);
        }
        // No ground yet. Keep the promised side and retry when the battle is active.
        return new InvasionPortal(center.z() < 0 ? From.SOUTH : From.NORTH, null);
    }

    Iterator<Cell> exits(Cell center, Function<Cell, Cell> surface) {
        int dx = feet == null ? side.x * DISTANCE : feet.x() - center.x();
        int dz = feet == null ? side.z * DISTANCE : feet.z() - center.z();
        return APPROACHES.stream()
                .filter(column -> column.side == side)
                .sorted(Comparator.comparingInt(column -> column.distanceSquared(dx, dz)))
                .toList().stream()
                .map(column -> surface.apply(column.at(center)))
                .filter(Objects::nonNull)
                .filter(this::notOnNewRoof)
                .iterator();
    }

    private boolean notOnNewRoof(Cell candidate) {
        return feet == null || candidate.x() != feet.x() || candidate.z() != feet.z() || candidate.y() <= feet.y();
    }
}
