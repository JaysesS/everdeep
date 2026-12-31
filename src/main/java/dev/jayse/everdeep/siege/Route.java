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

public record Route(List<Cell> steps, List<Cell> obstacles, double walkingSeconds) {
    private static final double TIME_TOLERANCE = 1e-9;

    public Route {
        steps = List.copyOf(steps);
        obstacles = List.copyOf(obstacles);
    }

    public Optional<Breach.Blow> blow(UUID enemy) {
        return Optional.ofNullable(target()).map(part -> new Breach.Blow(enemy, part));
    }

    private Cell target() {
        return steps.isEmpty() && !obstacles.isEmpty() ? obstacles.getFirst() : null;
    }

    public record Options(Assault mob, List<Route> paths, Map<Cell, Route> passages, Predicate<Cell> visible) {
        private List<Route> alternatives(List<Options> scouts) {
            var result = new ArrayList<>(paths);
            passages.forEach((cell, route) -> {
                if (scouts.stream().anyMatch(other -> mob.hears(other.mob) && other.visible.test(cell))) {
                    result.add(route);
                }
            });
            return result;
        }
    }

    static Map<UUID, Route> choose(long tick, List<Options> scouts, Breach breach, Breach.World world) {
        var routes = new HashMap<UUID, List<Route>>();
        var previous = new TreeMap<UUID, Cell>();
        var continuing = new HashMap<Cell, Set<UUID>>();
        var strength = new HashMap<Cell, Integer>();
        for (var scout : scouts) {
            var id = scout.mob.enemy();
            var alternatives = scout.alternatives(scouts);
            routes.put(id, alternatives);
            for (var route : alternatives) {
                for (var part : route.obstacles) {
                    strength.computeIfAbsent(part, cell -> {
                        var block = world.block(cell);
                        return block == null ? 0 : breach.remaining(cell, block);
                    });
                }
                route.blow(id).filter(hit -> breach.continuing(hit, tick, world)).ifPresent(hit -> {
                    previous.put(id, hit.part());
                    continuing.computeIfAbsent(hit.part(), ignored -> new HashSet<>()).add(id);
                });
            }
        }
        var orders = new HashMap<UUID, Route>();
        // Resolve prior attackers first, in UUID order. They can return to a gate when
        // a different group disperses. Bound circular dependencies to one wave of changes.
        for (int pass = 0; pass <= previous.size(); pass++) {
            boolean changed = false;
            for (var entry : previous.entrySet()) {
                var id = entry.getKey();
                var choice = fastest(id, routes.get(id), continuing, strength);
                var group = continuing.get(entry.getValue());
                boolean stays = choice != null && entry.getValue().equals(choice.target());
                changed |= stays ? group.add(id) : group.remove(id);
                if (choice != null) orders.put(id, choice);
            }
            if (!changed) break;
        }
        routes.forEach((id, alternatives) -> {
            if (previous.containsKey(id)) return;
            var choice = fastest(id, alternatives, continuing, strength);
            if (choice != null) orders.put(id, choice);
        });
        return Map.copyOf(orders);
    }

    private static Route fastest(UUID id, List<Route> alternatives, Map<Cell, Set<UUID>> continuing,
                                 Map<Cell, Integer> strength) {
        Route detour = null;
        Route breach = null;
        double walking = Double.POSITIVE_INFINITY;
        double breaking = Double.POSITIVE_INFINITY;
        for (var route : alternatives) {
            double seconds = route.duration(id, continuing, strength);
            if (route.obstacles.isEmpty()) {
                if (seconds < walking) {
                    walking = seconds;
                    detour = route;
                }
            } else if (seconds < breaking) {
                breaking = seconds;
                breach = route;
            }
        }
        return walking <= breaking + TIME_TOLERANCE ? detour : breach;
    }

    private double duration(UUID id, Map<Cell, Set<UUID>> continuing, Map<Cell, Integer> strength) {
        double seconds = walkingSeconds;
        for (var part : obstacles) {
            int remaining = strength.get(part);
            if (remaining <= 0) return Double.POSITIVE_INFINITY;
            var helpers = continuing.getOrDefault(part, Set.of());
            int attackers = helpers.size() + (helpers.contains(id) ? 0 : 1);
            seconds += (double) remaining / (attackers * Breach.DAMAGE);
        }
        return seconds;
    }
}
