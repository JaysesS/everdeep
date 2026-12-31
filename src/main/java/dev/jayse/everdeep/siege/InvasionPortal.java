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
    // The opening extends beyond the block and the entity query includes two more blocks.
    private static final int ENTITY_MARGIN = 3;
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

    static boolean approachesLoaded(Cell center, Wave.Planner planner) {
        return Siege.DefenceArea.around(center, Siege.DEFENCE_RADIUS + ENTITY_MARGIN).fullyLoaded(planner.loaded());
    }

    record Plan(From side, Cell feet, boolean moat) {}

    static Plan plan(Cell center, Wave.Planner planner) {
        boolean loading = false;
        for (var column : APPROACHES) {
            var target = column.at(center);
            var side = column.side;
            if (center.z() < 0 && side.x == 0) {
                side = side == From.NORTH ? From.SOUTH : From.NORTH;
                target = new Cell(target.x(), target.y(), center.z() - column.z);
            }
            if (!Siege.DefenceArea.around(target, ENTITY_MARGIN).fullyLoaded(planner.loaded())) {
                loading = true;
                continue;
            }
            var feet = planner.surface().apply(target);
            if (feet != null) return new InvasionPortal(side, feet).inspect(center, planner);
        }
        if (loading) return null;
        // No ground yet. Keep the promised side and retry when the battle is active.
        return new InvasionPortal(center.z() < 0 ? From.SOUTH : From.NORTH, null).inspect(center, planner);
    }

    private Cell destination(Cell center) {
        return feet != null ? feet : new Cell(center.x() + side.x * DISTANCE, center.y(), center.z() + side.z * DISTANCE);
    }

    private Plan inspect(Cell center, Wave.Planner planner) {
        var end = destination(center);
        int dx = end.x() - center.x();
        int dz = end.z() - center.z();
        int length = Math.max(Math.abs(dx), Math.abs(dz));
        boolean missing = false;
        // A confirmed crossing decides the whole approach, even if another section is unloaded.
        for (int step = 2; step < length; step++) {
            int x = center.x() + Math.round((float) dx * step / length);
            int z = center.z() + Math.round((float) dz * step / length);
            var crossing = crossing(center, new Cell(x, center.y(), z), planner);
            if (crossing == Crossing.MOAT) return new Plan(side, feet, true);
            if (crossing == Crossing.UNKNOWN) missing = true;
        }
        return missing ? null : new Plan(side, feet, false);
    }

    private enum Crossing { GAP, MOAT, UNKNOWN }

    private Crossing crossing(Cell center, Cell point, Wave.Planner planner) {
        Integer height = null;
        int sources = 0;
        int unknown = 0;
        // Check the minimum width before looking farther out for connected sources.
        for (int offset : new int[]{0, -1, 1}) {
            var column = across(center, point, offset);
            if (column == null) return Crossing.GAP;
            if (!planner.loaded().test(column.x() >> 4, column.z() >> 4)) {
                unknown++;
                continue;
            }
            var lava = planner.lavaSurface().apply(column);
            if (lava == null || height != null && lava.y() != height) return Crossing.GAP;
            height = lava.y();
            if (lava.source()) sources++;
        }
        // Even if each unseen column is a source, the strip must still fit inside the radius.
        int possible = sources + unknown;
        if (unknown > 0 && possible >= 2) return Crossing.UNKNOWN;
        if (sources >= 2) return Crossing.MOAT;

        for (int sign : new int[]{-1, 1}) {
            boolean connected = unknown == 0;
            for (int offset = 2 * sign; connected || possible < 2; offset += sign) {
                var column = across(center, point, offset);
                if (column == null) break;
                if (!planner.loaded().test(column.x() >> 4, column.z() >> 4)) {
                    connected = false;
                    possible++;
                    continue;
                }
                var lava = planner.lavaSurface().apply(column);
                if (lava == null || lava.y() != height) break;
                if (!lava.source()) continue;
                possible++;
                if (connected) sources++;
                if (sources >= 2) return Crossing.MOAT;
            }
        }
        return possible >= 2 ? Crossing.UNKNOWN : Crossing.GAP;
    }

    private Cell across(Cell center, Cell point, int offset) {
        int x = point.x() + offset * side.z;
        int z = point.z() - offset * side.x;
        if (Math.hypot(x - center.x(), z - center.z()) > Siege.DEFENCE_RADIUS) return null;
        return new Cell(x, center.y(), z);
    }

    Iterator<Cell> exits(Cell center, Function<Cell, Cell> surface) {
        var end = destination(center);
        int dx = end.x() - center.x();
        int dz = end.z() - center.z();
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
