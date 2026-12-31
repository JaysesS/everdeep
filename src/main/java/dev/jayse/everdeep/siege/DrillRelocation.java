package dev.jayse.everdeep.siege;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.PriorityQueue;

public final class DrillRelocation {
    public interface Site {
        Bounds bounds();
        Surface surface(int x, int z);
        void checkpoint();
        boolean ensureDrill(Cell target);
    }

    public record Bounds(int minX, int maxX, int minZ, int maxZ) {
        boolean contains(int x, int z) {
            return minX <= x && x <= maxX && minZ <= z && z <= maxZ;
        }
    }

    public record Surface(Cell position, boolean loading) {
        public static final Surface BLOCKED = new Surface(null, false);
        public static final Surface LOADING = new Surface(null, true);
    }

    private boolean planned;
    private Search search;

    DrillRelocation(boolean planned) { this.planned = planned; }

    boolean planned() { return planned; }

    boolean transfer(Map<Cell, AutoDrill> machines, MiningPortals.Platform platform) {
        if (machines.isEmpty()) return true;
        var site = platform.drills();
        if (site == null) return false;
        if (!planned) {
            var bounds = site.bounds();
            if (search == null || !search.bounds.equals(bounds)) search = new Search(machines, platform.exit(), bounds);
            if (!search.find(site)) return false;
            var relocated = new LinkedHashMap<Cell, AutoDrill>();
            machines.forEach((from, drill) -> relocated.put(search.places.get(from), drill.relocated()));
            machines.clear();
            machines.putAll(relocated);
            search = null;
            planned = true;
            // A partial installation must never become the next attempt's terrain.
            site.checkpoint();
        }
        boolean ready = true;
        for (var pos : machines.keySet()) {
            if (!site.ensureDrill(pos)) ready = false;
        }
        return ready;
    }

    private static final class Search {
        private final Map<Cell, AutoDrill> machines;
        private final Cell exit;
        private final Bounds bounds;
        private final Map<Cell, Cell> places = new LinkedHashMap<>();
        private final ArrayDeque<Cell> originals;
        private final ArrayDeque<Cell> displaced = new ArrayDeque<>();
        private final PriorityQueue<Column> nearest = new PriorityQueue<>(Comparator
                .comparingLong(Column::distance).thenComparingInt(Column::x).thenComparingInt(Column::z));

        Search(Map<Cell, AutoDrill> machines, Cell exit, Bounds bounds) {
            this.machines = machines;
            this.exit = exit;
            this.bounds = bounds;
            originals = new ArrayDeque<>(machines.keySet());
        }

        boolean find(Site site) {
            // Reserve usable original columns before looking for replacements.
            for (int count = 0; count < 256; count++) {
                if (!originals.isEmpty()) {
                    var from = originals.getFirst();
                    var surface = inspect(site, from, from.x(), from.z());
                    if (surface.loading()) return false;
                    originals.removeFirst();
                    if (surface.position() == null) displaced.add(from);
                    else places.put(from, surface.position());
                } else if (!displaced.isEmpty()) {
                    var from = displaced.getFirst();
                    if (nearest.isEmpty()) {
                        offer(from, Math.clamp(from.x(), bounds.minX, bounds.maxX),
                                Math.clamp(from.z(), bounds.minZ, bounds.maxZ));
                    }
                    var column = nearest.element();
                    var surface = inspect(site, from, column.x, column.z);
                    if (surface.loading()) return false;
                    if (surface.position() == null) {
                        expand(from, nearest.remove());
                        if (nearest.isEmpty()) return false;
                    } else {
                        places.put(displaced.removeFirst(), surface.position());
                        nearest.clear();
                    }
                } else return true;
            }
            return originals.isEmpty() && displaced.isEmpty();
        }

        private Surface inspect(Site site, Cell from, int x, int z) {
            if (!bounds.contains(x, z)) return Surface.BLOCKED;
            int radius = machines.get(from).radius();
            if (x + radius >= exit.x() - MiningPortals.WEST && x - radius <= exit.x() + MiningPortals.EAST
                    && Math.abs(z - exit.z()) <= MiningPortals.DEPTH + radius) return Surface.BLOCKED;
            for (var entry : places.entrySet()) {
                var other = entry.getValue();
                int reach = Math.max(radius, machines.get(entry.getKey()).radius());
                if (Math.abs(x - other.x()) <= reach && Math.abs(z - other.z()) <= reach) return Surface.BLOCKED;
            }
            return site.surface(x, z);
        }

        // Expand along the central row, then away from it. Each column has exactly one predecessor.
        private void expand(Cell from, Column column) {
            int x = column.x;
            int z = column.z;
            if (z == Math.clamp(from.z(), bounds.minZ, bounds.maxZ)) {
                if (x <= from.x()) offer(from, x - 1, z);
                if (x >= from.x()) offer(from, x + 1, z);
            }
            if (z <= from.z()) offer(from, x, z - 1);
            if (z >= from.z()) offer(from, x, z + 1);
        }

        private void offer(Cell from, int x, int z) {
            if (!bounds.contains(x, z)) return;
            long dx = x - from.x();
            long dz = z - from.z();
            nearest.add(new Column(x, z, dx * dx + dz * dz));
        }

        private record Column(int x, int z, long distance) {}
    }
}
