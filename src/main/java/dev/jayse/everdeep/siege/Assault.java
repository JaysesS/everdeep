package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

public record Assault(UUID enemy, double x, double y, double z) {
    private static final int DETECTION_RADIUS = 16;
    static final int BOW_RANGE = 15;

    public record Defender(UUID id, double x, double y, double z, boolean visible, boolean alive,
                           boolean spectator, boolean creative) {
        private boolean exposed(Cell center) {
            if (!visible || !alive || spectator || creative) return false;
            return squared(x - center.x() - 0.5, y - center.y(), z - center.z() - 0.5)
                    <= Siege.DEFENCE_RADIUS * Siege.DEFENCE_RADIUS;
        }
    }

    public record Aim(Cell center, Defender player) {
        public boolean atCore() {
            return player == null;
        }

        public UUID defender() {
            return atCore() ? null : player.id();
        }

        public boolean canShootPlayer(double x, double y, double z) {
            return !atCore() && squared(x - player.x, y - player.y, z - player.z) <= BOW_RANGE * BOW_RANGE;
        }

        // A lower bound on the walk to bow range. The actual shot still needs a clear ray.
        private double approach(Cell feet) {
            double distance = atCore()
                    ? Math.hypot(Math.max(0, Math.abs(feet.x() - center.x()) - 1.5),
                                 Math.max(0, Math.abs(feet.z() - center.z()) - 1.5))
                    : Math.sqrt(squared(feet.x() + 0.5 - player.x, feet.y() - player.y, feet.z() + 0.5 - player.z));
            return Math.max(0, distance - BOW_RANGE);
        }

        public List<Cell> firingPath(Cell start, double range, Function<Cell, List<Cell>> steps, Predicate<Cell> clear) {
            var open = new PriorityQueue<>(Comparator.comparingDouble(Step::estimate)
                    .thenComparingInt(s -> s.feet.x()).thenComparingInt(s -> s.feet.y()).thenComparingInt(s -> s.feet.z()));
            var best = new HashMap<Cell, Double>();
            open.add(new Step(start, 0, approach(start), null));
            best.put(start, 0.0);
            while (!open.isEmpty()) {
                var here = open.remove();
                if (here.estimate() > range) break;
                var feet = here.feet;
                if (here.walked > best.get(feet)) continue;
                if (here.remaining == 0 && clear.test(feet)) return here.path();
                for (var next : steps.apply(feet)) {
                    double walked = here.walked + Math.sqrt(squared(next.x() - feet.x(),
                            next.y() - feet.y(), next.z() - feet.z()));
                    if (walked >= best.getOrDefault(next, Double.POSITIVE_INFINITY)) continue;
                    double remaining = approach(next);
                    if (walked + remaining > range) continue;
                    best.put(next, walked);
                    open.add(new Step(next, walked, remaining, here));
                }
            }
            return List.of();
        }

        private record Step(Cell feet, double walked, double remaining, Step previous) {
            double estimate() {
                return walked + remaining;
            }

            List<Cell> path() {
                var route = new ArrayList<Cell>();
                for (var step = this; step != null; step = step.previous) route.add(step.feet);
                return route.reversed();
            }
        }
    }

    Aim aim(Cell center, List<Defender> players, Predicate<UUID> eligible) {
        return players.stream().filter(p -> eligible.test(p.id()) && p.exposed(center))
                .filter(p -> distanceSquared(p) <= DETECTION_RADIUS * DETECTION_RADIUS)
                .min(Comparator.comparingDouble(this::distanceSquared).thenComparing(Defender::id))
                .map(p -> new Aim(center, p)).orElse(new Aim(center, null));
    }

    private double distanceSquared(Defender player) {
        return squared(x - player.x, y - player.y, z - player.z);
    }

    private static double squared(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz;
    }
}
