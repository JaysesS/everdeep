package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Pusher {
    private static final int PROTECTION_TICKS = 60;
    private static final double REACH = .125;
    private final Map<UUID, Long> protectedUntil = new HashMap<>();

    public interface Field {
        Weapon.Target target(UUID id);
        Wave.Rank rank(UUID id);
        boolean push(UUID id, double dx, double dz);
    }

    boolean activate(Cell pos, Wave.From face, double blocks, long tick, Set<UUID> enemies, Field field) {
        UUID chosen = null;
        double distance = 0;
        double closest = REACH;
        for (var id : enemies) {
            if (protectedUntil.getOrDefault(id, Long.MIN_VALUE) > tick) continue;
            var target = field.target(id);
            if (target == null || !id.equals(target.id())) continue;
            double gap = gap(pos, face, target);
            if (gap < -1e-7 || gap > closest) continue;
            if (gap == closest && chosen != null && id.compareTo(chosen) >= 0) continue;
            var rank = field.rank(id);
            if (rank == Wave.Rank.BOSS) continue;
            chosen = id;
            distance = rank == Wave.Rank.MINI_BOSS ? blocks * .5 : blocks;
            closest = gap;
        }
        if (chosen == null) return false;
        if (!field.push(chosen, face.x * distance, face.z * distance)) return false;
        protectedUntil.put(chosen, tick + PROTECTION_TICKS);
        return true;
    }

    private static double gap(Cell pos, Wave.From face, Weapon.Target body) {
        var min = body.min();
        var max = body.max();
        if (min.y() >= pos.y() + 1 || max.y() <= pos.y()) return Double.POSITIVE_INFINITY;
        if (face.x == 0 && (max.x() <= pos.x() || min.x() >= pos.x() + 1)) return Double.POSITIVE_INFINITY;
        if (face.z == 0 && (max.z() <= pos.z() || min.z() >= pos.z() + 1)) return Double.POSITIVE_INFINITY;
        return switch (face) {
            case NORTH -> pos.z() - max.z();
            case SOUTH -> min.z() - (pos.z() + 1);
            case WEST -> pos.x() - max.x();
            case EAST -> min.x() - (pos.x() + 1);
        };
    }

    Map<UUID, Long> protection() { return Map.copyOf(protectedUntil); }

    boolean advance(long previous, long now) {
        if (protectedUntil.isEmpty()) return false;
        long gap = now - previous - 1;
        if (gap > 0) protectedUntil.replaceAll((id, until) -> until + gap);
        protectedUntil.values().removeIf(until -> until <= now);
        return true;
    }

    void restore(UUID id, long until, long now) {
        if (until > now) protectedUntil.put(id, until - now > PROTECTION_TICKS ? now + PROTECTION_TICKS : until);
    }

    void forget(UUID id) { protectedUntil.remove(id); }
    void clear() { protectedUntil.clear(); }
}
