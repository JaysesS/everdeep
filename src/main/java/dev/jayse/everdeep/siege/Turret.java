package dev.jayse.everdeep.siege;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public record Turret(GearRarity rarity, int arrows, long battle, long readyAt) {
    public static final int CAPACITY = 64;
    static final double DAMAGE = 6;

    public interface Field {
        Target target(UUID id);
        boolean visible(Cell pos, Target target);
        void hit(Shot shot);
    }

    public record Target(UUID id, double x, double y, double z) {
        double distanceSquared(Cell pos) {
            double dx = x - (pos.x() + .5);
            double dy = y - (pos.y() + .5);
            double dz = z - (pos.z() + .5);
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public record Shot(Cell origin, Target target, double damage, int remaining, int range) {
        public boolean visibleTo(double x, double y, double z) {
            double dx = x - (origin.x() + .5);
            double dy = y - (origin.y() + .5);
            double dz = z - (origin.z() + .5);
            return dx * dx + dy * dy + dz * dz <= 32 * 32;
        }
    }

    public record Salvage(Optional<GearRarity> item, int arrows) {}

    Salvage salvage(boolean reclaim) {
        return new Salvage(reclaim ? Optional.of(rarity) : Optional.empty(), arrows);
    }

    public int range() { return 12 + 2 * rarity.ordinal(); }

    public int interval() {
        return switch (rarity) {
            case COMMON -> 30;
            case UNCOMMON -> 25;
            case RARE -> 20;
            case EPIC -> 17;
            case LEGENDARY -> 15;
        };
    }

    Turret reload(int count) {
        return new Turret(rarity, arrows + count, battle, readyAt);
    }

    Turret waitUntilReady(long battleId, long now) {
        return new Turret(rarity, arrows, battleId, now + interval());
    }

    Target aim(Cell pos, Set<UUID> enemies, Field field) {
        double closest = range() * range();
        Target chosen = null;
        for (var id : enemies) {
            var target = field.target(id);
            if (target == null || !id.equals(target.id())) continue;
            double distance = target.distanceSquared(pos);
            if (!(distance <= closest)) continue;
            if (distance == closest && chosen != null && id.compareTo(chosen.id()) >= 0) continue;
            if (!field.visible(pos, target)) continue;
            closest = distance;
            chosen = target;
        }
        return chosen;
    }
}
