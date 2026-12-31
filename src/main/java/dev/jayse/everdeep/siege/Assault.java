package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public record Assault(UUID enemy, double x, double y, double z) {
    public static final int DETECTION_RADIUS = 16;
    static final int BOW_RANGE = 15;

    public record Defender(UUID id, double x, double y, double z, boolean visible, boolean alive,
                           boolean spectator, boolean creative) {
        private double distanceSquared(double fromX, double fromY, double fromZ) {
            return squared(fromX - x, fromY - y, fromZ - z);
        }

        private boolean exposed(Cell center) {
            if (!visible || !alive || spectator || creative) return false;
            return distanceSquared(center.x() + 0.5, center.y(), center.z() + 0.5)
                    <= Siege.DEFENCE_RADIUS * Siege.DEFENCE_RADIUS;
        }
    }

    public enum Action { ADVANCE, SEEK_SHOT, MELEE, SHOOT, HIT_CORE }
    public enum Movement { STOP, POSITIONED, WAIT_FOR_ROUTE, TO_CORE, PURSUE }

    boolean hears(Assault other) {
        return squared(x - other.x, y - other.y, z - other.z) <= DETECTION_RADIUS * DETECTION_RADIUS;
    }

    public record Order(Action action, CoreAttack attack) {
        public UUID defender() {
            return attack.target();
        }

        public Movement move(BooleanSupplier takePosition, BooleanSupplier survey) {
            if (action != Action.ADVANCE && action != Action.SEEK_SHOT) return Movement.STOP;
            if (action == Action.SEEK_SHOT && takePosition.getAsBoolean()) return Movement.POSITIONED;
            if (defender() != null) return Movement.PURSUE;
            return survey.getAsBoolean() ? Movement.WAIT_FOR_ROUTE : Movement.TO_CORE;
        }
    }

    public record Aim(Assault attacker, Cell center, Defender player) {
        public boolean atCore() {
            return player == null;
        }

        public UUID defender() {
            return atCore() ? null : player.id();
        }

        public Optional<Cell> barrier(double width, double height, Breach.Trace trace) {
            if (!atCore()) return Optional.empty();
            return Breach.barrier(attacker, center, width, height, trace);
        }

        public Optional<Breach.Blow> obstacle(double width, double height, Breach.Trace trace, Breach.World world) {
            return barrier(width, height, trace).filter(part -> {
                var block = world.block(part);
                return block != null && block.strength() > 0;
            }).map(part -> new Breach.Blow(attacker.enemy(), part));
        }

        public boolean canShootPlayer(double x, double y, double z) {
            return !atCore() && player.distanceSquared(x, y, z) <= BOW_RANGE * BOW_RANGE;
        }

        public Order order(double eyeX, double eyeY, double eyeZ, Predicate<Cell> visible, boolean bow, boolean meleeReach) {
            var attack = new CoreAttack(attacker.enemy, defender(), eyeX, eyeY, eyeZ, visible, bow);
            if (atCore()) {
                if (attack.nearestPart(center).isPresent()) return new Order(Action.HIT_CORE, attack);
            } else if (bow ? canShootPlayer(attacker.x, attacker.y, attacker.z) : meleeReach) {
                return new Order(bow ? Action.SHOOT : Action.MELEE, attack);
            }
            return new Order(bow ? Action.SEEK_SHOT : Action.ADVANCE, attack);
        }

        // A lower bound on the walk to bow range. The actual shot still needs a clear ray.
        private double approach(Cell feet) {
            double distance = atCore()
                    ? Math.hypot(Math.max(0, Math.abs(feet.x() - center.x()) - 1.5),
                                 Math.max(0, Math.abs(feet.z() - center.z()) - 1.5))
                    : Math.hypot(feet.x() + 0.5 - player.x, feet.z() + 0.5 - player.z);
            return Math.max(0, distance - BOW_RANGE);
        }

        public List<Cell> firingPath(Cell start, double range, Function<Cell, List<Cell>> steps,
                                     ToDoubleFunction<Cell> floor, Predicate<Cell> clear) {
            return firingPath(start, range, steps, floor, clear, Traps.NONE, 0);
        }

        public List<Cell> firingPath(Cell start, double range, Function<Cell, List<Cell>> steps,
                                     ToDoubleFunction<Cell> floor, Predicate<Cell> clear,
                                     Traps traps, double speed) {
            var first = findShot(start, range, steps, floor, clear);
            if (first == null) return List.of();
            var path = first.path();
            if (!traps.crosses(start, path.subList(1, path.size()))) return path;
            var safe = findShot(start, Math.min(range, first.walked + speed * traps.seconds()),
                    cell -> steps.apply(cell).stream().filter(next -> !traps.crosses(cell, next)).toList(), floor, clear);
            return safe == null ? path : safe.path();
        }

        private Step findShot(Cell start, double range, Function<Cell, List<Cell>> steps,
                              ToDoubleFunction<Cell> floor, Predicate<Cell> clear) {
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
                if (here.remaining == 0 && (atCore() || canShootPlayer(feet.x() + 0.5, floor.applyAsDouble(feet),
                        feet.z() + 0.5)) && clear.test(feet)) return here;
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
            return null;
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
                .map(p -> new Aim(this, center, p)).orElse(new Aim(this, center, null));
    }

    private double distanceSquared(Defender player) {
        return player.distanceSquared(x, y, z);
    }

    private static double squared(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz;
    }
}
