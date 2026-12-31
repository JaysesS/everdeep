package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public record Route(List<Cell> steps, List<Cell> obstacles, double walkingSeconds) {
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
        var continuing = new HashMap<Cell, Set<UUID>>();
        for (var scout : scouts) {
            var id = scout.mob.enemy();
            var alternatives = scout.alternatives(scouts);
            routes.put(id, alternatives);
            for (var route : alternatives) {
                route.blow(id).filter(hit -> breach.continuing(hit, tick, world)).ifPresent(hit ->
                        continuing.computeIfAbsent(hit.part(), ignored -> new HashSet<>()).add(id));
            }
        }
        // All enemies decide against the same snapshot. Each retry removes at least one attacker.
        var orders = new HashMap<UUID, Route>();
        boolean left;
        do {
            routes.forEach((id, alternatives) -> {
                Route best = null;
                double time = Double.POSITIVE_INFINITY;
                for (var route : alternatives) {
                    double seconds = route.duration(id, continuing, breach, world);
                    if (seconds < time || seconds == time && best != null && !best.obstacles.isEmpty() && route.obstacles.isEmpty()) {
                        best = route;
                        time = seconds;
                    }
                }
                if (best != null) orders.put(id, best);
            });
            left = false;
            for (var entry : continuing.entrySet()) {
                left |= entry.getValue().removeIf(id -> !orders.containsKey(id)
                        || !entry.getKey().equals(orders.get(id).target()));
            }
        } while (left);
        return Map.copyOf(orders);
    }

    private double duration(UUID id, Map<Cell, Set<UUID>> continuing, Breach breach, Breach.World world) {
        double seconds = walkingSeconds;
        for (var part : obstacles) {
            var block = world.block(part);
            if (block == null || block.strength() <= 0) return Double.POSITIVE_INFINITY;
            var helpers = continuing.getOrDefault(part, Set.of());
            int attackers = helpers.size() + (helpers.contains(id) ? 0 : 1);
            seconds += (double) breach.remaining(part, block) / (attackers * Breach.DAMAGE);
        }
        return seconds;
    }
}
