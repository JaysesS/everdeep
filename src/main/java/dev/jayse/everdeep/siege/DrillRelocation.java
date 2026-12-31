package dev.jayse.everdeep.siege;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class DrillRelocation {
    public interface Site {
        Bounds bounds();
        Surface surface(int x, int z);
        void checkpoint(boolean revised);
        Installation ensureDrill(Cell target);
        boolean clearDrill(Cell target);
    }

    public enum Installation { INSTALLED, WAITING, UNSUITABLE }

    public record Bounds(int minX, int maxX, int minZ, int maxZ) {
        boolean contains(int x, int z) {
            return minX <= x && x <= maxX && minZ <= z && z <= maxZ;
        }
    }

    public sealed interface Surface {}
    public record Place(Cell position) implements Surface {}
    public enum Unavailable implements Surface { BLOCKED, LOADING }

    private boolean planned;
    private Search search;

    DrillRelocation(boolean planned) { this.planned = planned; }

    boolean planned() { return planned; }

    void changed(int x, int z) {
        if (search != null) search.changed(x, z);
    }

    boolean transfer(Map<Cell, AutoDrill> machines, MiningPortals.Platform platform) {
        if (machines.isEmpty()) return true;
        var site = platform.drills();
        if (site == null) return false;
        boolean initial = !planned;
        if (initial && !plan(machines, platform, Set.of())) return false;

        // Keep requesting waiting chunks even while another drill needs a long search.
        var displaced = new HashSet<Cell>();
        boolean waiting = false;
        for (var pos : machines.keySet()) {
            var result = site.ensureDrill(pos);
            if (result == Installation.UNSUITABLE) displaced.add(pos);
            if (result == Installation.WAITING) waiting = true;
        }
        // A missing chunk can conceal another displaced drill. Choose replacements together.
        if (waiting) {
            if (search != null && !search.retry.equals(displaced)) search = null;
            return false;
        }
        if (displaced.isEmpty()) search = null;
        else if (!initial) plan(machines, platform, displaced);
        return displaced.isEmpty();
    }

    private boolean plan(Map<Cell, AutoDrill> machines, MiningPortals.Platform platform, Set<Cell> retry) {
        var site = platform.drills();
        var bounds = site.bounds();
        if (search == null || !search.bounds.equals(bounds) || !search.retry.equals(retry)) {
            search = new Search(machines, platform.exit(), bounds, retry);
        }
        if (!search.find(site) || !search.changed.isEmpty()) return false;
        var relocated = new LinkedHashMap<Cell, AutoDrill>();
        machines.forEach((from, drill) -> relocated.put(search.places.get(from), drill.relocated()));
        for (var pos : search.installed) {
            if (!relocated.containsKey(pos) && !site.clearDrill(pos)) {
                search = null;
                return false;
            }
        }
        machines.clear();
        machines.putAll(relocated);
        search = null;
        boolean revised = planned;
        planned = true;
        // A partial installation must never become the next attempt's terrain.
        site.checkpoint(revised);
        return true;
    }

    private static final class Search {
        private final Map<Cell, AutoDrill> machines;
        private final Cell exit;
        private final Bounds bounds;
        private final Set<Cell> retry;
        private final Set<Cell> installed = new HashSet<>();
        private record Position(int x, int z) {}
        private final Map<Position, Surface> observed = new HashMap<>();
        private final LinkedHashSet<Position> changed = new LinkedHashSet<>();
        private final Map<Cell, Cell> places = new LinkedHashMap<>();
        private final ArrayDeque<Cell> originals = new ArrayDeque<>();
        private final ArrayDeque<Cell> displaced = new ArrayDeque<>();
        private static final Comparator<Column> ORDER = Comparator.comparingLong(Column::distance)
                .thenComparingInt(Column::x).thenComparingInt(Column::z);
        private record Choice(Cell from, PriorityQueue<Column> alternatives) {}
        private final ArrayDeque<Choice> choices = new ArrayDeque<>();
        private PriorityQueue<Column> nearest = new PriorityQueue<>(ORDER);
        private List<Cell> pending;
        private static final int COLUMNS_PER_TICK = 256;

        Search(Map<Cell, AutoDrill> machines, Cell exit, Bounds bounds, Set<Cell> retry) {
            this.machines = machines;
            this.exit = exit;
            this.bounds = bounds;
            this.retry = retry;
            if (!retry.isEmpty()) {
                installed.addAll(machines.keySet());
                installed.removeAll(retry);
            }
            restart();
        }

        private void restart() {
            observed.clear();
            changed.clear();
            places.clear();
            originals.clear();
            displaced.clear();
            choices.clear();
            nearest.clear();
            pending = null;
            for (var pos : machines.keySet()) {
                if (retry.isEmpty() || retry.contains(pos)) originals.add(pos);
                else places.put(pos, pos);
            }
        }

        void changed(int x, int z) {
            var column = new Position(x, z);
            if (observed.containsKey(column)) changed.add(column);
        }

        boolean find(Site site) {
            // Reserve usable original columns before looking for replacements.
            for (int count = 0; count < COLUMNS_PER_TICK; count++) {
                if (!changed.isEmpty()) {
                    var column = changed.getFirst();
                    var actual = site.surface(column.x, column.z);
                    if (actual == Unavailable.LOADING) return false;
                    if (!actual.equals(observed.get(column))) restart();
                    else changed.remove(column);
                } else if (!originals.isEmpty()) {
                    var from = originals.getFirst();
                    var surface = inspect(site, from, from.x(), from.z());
                    if (surface == Unavailable.LOADING) return false;
                    originals.removeFirst();
                    if (surface instanceof Place place) places.put(from, place.position());
                    else displaced.add(from);
                } else if (!displaced.isEmpty()) {
                    var from = displaced.getFirst();
                    if (nearest.isEmpty()) {
                        offer(from, Math.clamp(from.x(), bounds.minX, bounds.maxX),
                                Math.clamp(from.z(), bounds.minZ, bounds.maxZ));
                    }
                    var column = nearest.element();
                    var surface = inspect(site, from, column.x, column.z);
                    if (surface == Unavailable.LOADING) return false;
                    expand(from, nearest.remove());
                    if (surface instanceof Place place) {
                        places.put(displaced.removeFirst(), place.position());
                        choices.addLast(new Choice(from, nearest));
                        nearest = new PriorityQueue<>(ORDER);
                    } else if (nearest.isEmpty()) {
                        reconsiderReplacement();
                        return false;
                    }
                } else {
                    return confirm(site, COLUMNS_PER_TICK - count);
                }
            }
            return false;
        }

        private boolean confirm(Site site, int remaining) {
            // Check each batch together, including positions chosen before a chunk finished loading.
            if (pending == null) {
                pending = places.values().stream().filter(pos -> !installed.contains(pos)).toList();
                if (remaining < Math.min(pending.size(), COLUMNS_PER_TICK)) return false;
            }
            int batch = Math.min(pending.size(), remaining);
            boolean waiting = false;
            for (var target : pending.subList(0, batch)) {
                var surface = site.surface(target.x(), target.z());
                if (surface == Unavailable.LOADING) waiting = true;
                else if (!(surface instanceof Place place) || !place.position().equals(target)) {
                    restart();
                    return false;
                }
            }
            if (waiting) return false;
            pending = pending.subList(batch, pending.size());
            return pending.isEmpty();
        }

        // An early replacement may leave no room for a later drill on a small island.
        private void reconsiderReplacement() {
            while (!choices.isEmpty()) {
                var previous = choices.removeLast();
                places.remove(previous.from);
                displaced.addFirst(previous.from);
                nearest = previous.alternatives;
                if (!nearest.isEmpty()) return;
            }
            if (!places.isEmpty()) {
                // No solution preserved every original. Try a complete layout in installation order.
                places.clear();
                displaced.clear();
                displaced.addAll(machines.keySet());
                return;
            }
            restart();
        }

        private Surface inspect(Site site, Cell from, int x, int z) {
            if (!bounds.contains(x, z)) return Unavailable.BLOCKED;
            int radius = machines.get(from).radius();
            if (x + radius >= exit.x() - MiningPortals.WEST && x - radius <= exit.x() + MiningPortals.EAST
                    && Math.abs(z - exit.z()) <= MiningPortals.DEPTH + radius) return Unavailable.BLOCKED;
            for (var entry : places.entrySet()) {
                var other = entry.getValue();
                int reach = Math.max(radius, machines.get(entry.getKey()).radius());
                if (Math.abs(x - other.x()) <= reach && Math.abs(z - other.z()) <= reach) return Unavailable.BLOCKED;
            }
            // The installed block is not terrain. Its support was checked in this tick.
            for (var pos : installed) {
                if (pos.x() == x && pos.z() == z) return new Place(pos);
            }
            var surface = site.surface(x, z);
            if (surface != Unavailable.LOADING) observed.put(new Position(x, z), surface);
            return surface;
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
