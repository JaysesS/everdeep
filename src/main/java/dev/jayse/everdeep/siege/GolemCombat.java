package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

public record GolemCombat(UUID boss, long lastTick, int elapsed, Set<UUID> warned) {
    public static final int HEALTH = 80;
    public static final int PERIOD = 10 * 20;
    public static final int WARNING = 20;
    public static final double RADIUS = 5;
    private static final double STRENGTH = 1.2;

    public record Target(UUID player, double dx, double dy, double dz, boolean visible,
                         boolean alive, boolean spectator, boolean creative) {
        private boolean inRange() {
            return alive && !spectator && !creative && visible && dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS;
        }

        private Push outward() {
            double length = Math.hypot(dx, dz);
            return length == 0 ? new Push(0, 1, STRENGTH) : new Push(dx / length, dz / length, STRENGTH);
        }
    }

    public record Push(double x, double z, double strength) {}

    public record Pulse(boolean impact, Map<UUID, Push> targets) {
        public Pulse {
            targets = Map.copyOf(targets);
        }
    }

    public GolemCombat {
        warned = Set.copyOf(warned);
    }

    public GolemCombat(UUID boss) {
        this(boss, -1, 0, Set.of());
    }

    GolemCombat warning(Set<UUID> targets) {
        return new GolemCombat(boss, lastTick, elapsed, targets);
    }

    GolemCombat advance(long tick) {
        int next = (elapsed + 1) % PERIOD;
        return new GolemCombat(boss, tick, next, next == 0 ? Set.of() : warned);
    }

    Optional<Pulse> pulse(Supplier<List<Target>> nearby, Predicate<UUID> eligible) {
        if (elapsed != 0 && elapsed != PERIOD - WARNING) return Optional.empty();
        var targets = new HashMap<UUID, Push>();
        for (var candidate : nearby.get()) {
            if (candidate.inRange() && eligible.test(candidate.player())) {
                targets.put(candidate.player(), candidate.outward());
            }
        }
        return Optional.of(new Pulse(elapsed == 0, targets));
    }
}
