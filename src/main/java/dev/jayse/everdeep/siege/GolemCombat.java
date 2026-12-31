package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

public record GolemCombat(UUID boss, long lastTick, int elapsed) {
    public static final int HEALTH = 80;
    public static final int PERIOD = 10 * 20;
    public static final int WARNING = 20;
    public static final double RADIUS = 5;
    private static final double STRENGTH = 1.2;

    public record Target(UUID player, double dx, double dy, double dz, boolean visible) {
        private boolean inRange() {
            return visible && dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS;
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

    public GolemCombat(UUID boss) {
        this(boss, -1, 0);
    }

    GolemCombat advance(long tick) {
        return new GolemCombat(boss, tick, (elapsed + 1) % PERIOD);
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
