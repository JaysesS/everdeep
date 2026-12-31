package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public record Route(List<Cell> steps, List<Cell> obstacles, double walkingSeconds, List<Cell> construction) {
    private static final double TIME_TOLERANCE = 1e-9;

    public Route {
        steps = List.copyOf(steps);
        obstacles = List.copyOf(obstacles);
        construction = List.copyOf(construction);
    }

    public Route(List<Cell> steps, List<Cell> obstacles, double walkingSeconds) {
        this(steps, obstacles, walkingSeconds, List.of());
    }

    public Optional<Breach.Blow> blow(UUID enemy) {
        return Optional.ofNullable(target()).map(part -> new Breach.Blow(enemy, part));
    }

    private Cell target() {
        return steps.isEmpty() && !obstacles.isEmpty() ? obstacles.getFirst() : null;
    }

    private record Estimate(Route route, double seconds) {}

    public record Options(Assault mob, List<Route> paths, Map<Cell, Route> passages, Predicate<Cell> visible,
                          ToDoubleFunction<Route> estimate) {
        public Options(Assault mob, List<Route> paths, Map<Cell, Route> passages, Predicate<Cell> visible) {
            this(mob, paths, passages, visible, Route::walkingSeconds);
        }

        public boolean isEmpty() {
            return paths.isEmpty() && passages.isEmpty();
        }

        private List<Estimate> alternatives(List<Options> scouts) {
            var result = new ArrayList<>(paths);
            passages.forEach((cell, route) -> {
                if (scouts.stream().anyMatch(other -> mob.hears(other.mob) && other.visible.test(cell))) {
                    result.add(route);
                }
            });
            return result.stream().map(route -> new Estimate(route, estimate.applyAsDouble(route))).toList();
        }
    }

    // Both halves of a door share one obstacle. Keep the actual impact point on the route.
    private record Obstacle(Cell base, int remaining, Set<UUID> attackers) {
        double seconds(UUID id) {
            if (remaining <= 0) return Double.POSITIVE_INFINITY;
            int count = attackers.size() + (attackers.contains(id) ? 0 : 1);
            return (double) remaining / (count * Breach.DAMAGE);
        }
    }

    static Map<UUID, Route> choose(long tick, List<Options> scouts, Breach breach, Breach.World world) {
        var routes = new HashMap<UUID, List<Estimate>>();
        var previous = new TreeMap<UUID, Obstacle>();
        var obstacles = new HashMap<Cell, Obstacle>();
        for (var scout : scouts) {
            var id = scout.mob.enemy();
            var alternatives = scout.alternatives(scouts);
            routes.put(id, alternatives);
            for (var alternative : alternatives) {
                var route = alternative.route;
                for (var part : route.obstacles) {
                    if (obstacles.containsKey(part)) continue;
                    var base = Breach.base(part, world);
                    var obstacle = obstacles.computeIfAbsent(base, cell -> {
                        var block = world.block(cell);
                        return new Obstacle(cell, block == null ? 0 : breach.remaining(cell, block), new HashSet<>());
                    });
                    obstacles.put(part, obstacle);
                }
                var target = obstacles.get(route.target());
                if (target != null && breach.continuing(new Breach.Blow(id, target.base), tick, world)) {
                    previous.put(id, target);
                    target.attackers.add(id);
                }
            }
        }
        var orders = new HashMap<UUID, Route>();
        // Resolve prior attackers first, in UUID order. They can return to a gate when
        // a different group disperses. Bound circular dependencies to one wave of changes.
        for (int pass = 0; pass <= previous.size(); pass++) {
            boolean changed = false;
            for (var entry : previous.entrySet()) {
                var id = entry.getKey();
                var choice = fastest(id, routes.get(id), obstacles);
                var group = entry.getValue().attackers;
                boolean stays = choice != null && entry.getValue() == obstacles.get(choice.target());
                changed |= stays ? group.add(id) : group.remove(id);
                if (choice != null) orders.put(id, choice);
            }
            if (!changed) break;
        }
        routes.forEach((id, alternatives) -> {
            if (previous.containsKey(id)) return;
            var choice = fastest(id, alternatives, obstacles);
            if (choice != null) orders.put(id, choice);
        });
        return Map.copyOf(orders);
    }

    private static Route fastest(UUID id, List<Estimate> alternatives, Map<Cell, Obstacle> obstacles) {
        Route detour = null;
        Route breach = null;
        Route crossing = null;
        double walking = Double.POSITIVE_INFINITY;
        double breaking = Double.POSITIVE_INFINITY;
        double building = Double.POSITIVE_INFINITY;
        for (var alternative : alternatives) {
            var route = alternative.route;
            double seconds = alternative.seconds;
            for (var part : route.obstacles) {
                var obstacle = obstacles.get(part);
                if (!part.equals(obstacle.base) && route.obstacles.contains(obstacle.base)) continue;
                seconds += obstacle.seconds(id);
            }
            if (!route.construction.isEmpty()) {
                seconds += Builder.BUILD_SECONDS;
                if (seconds < building) {
                    building = seconds;
                    crossing = route;
                }
            } else if (route.obstacles.isEmpty()) {
                if (seconds < walking) {
                    walking = seconds;
                    detour = route;
                }
            } else if (seconds < breaking) {
                breaking = seconds;
                breach = route;
            }
        }
        if (building + TIME_TOLERANCE < Math.min(walking, breaking)) return crossing;
        return walking <= breaking + TIME_TOLERANCE ? detour : breach;
    }
}
