package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public record Weapon(Kind kind, GearRarity rarity, int ammo, long battle, long readyAt) {
    public static final int CAPACITY = 64;
    static final double BLAST_RADIUS = 2;

    // Subtracting rounded coordinates can put a boundary point just outside the sphere.
    static double squaredLimit(double radius, double x, double y, double z) {
        double scale = Math.max(radius, Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))));
        double inclusive = radius + 2 * Math.ulp(scale);
        return inclusive * inclusive;
    }

    public enum Kind {
        TURRET(6), LAUNCHER(5);

        final double damage;

        Kind(double damage) { this.damage = damage; }
    }

    public interface Field {
        Target target(UUID id);
        boolean visible(Cell pos, Target target);
        boolean exposed(Target impact, Target target);
        void hit(Shot shot);
    }

    public record Target(UUID id, double x, double y, double z) {
        private BigDecimal preciseDistanceSquared(Cell pos) {
            return BigDecimal.valueOf(x).subtract(BigDecimal.valueOf(pos.x() + .5)).pow(2)
                    .add(BigDecimal.valueOf(y).subtract(BigDecimal.valueOf(pos.y() + .5)).pow(2))
                    .add(BigDecimal.valueOf(z).subtract(BigDecimal.valueOf(pos.z() + .5)).pow(2));
        }

        double distanceSquared(double fromX, double fromY, double fromZ) {
            double dx = x - fromX;
            double dy = y - fromY;
            double dz = z - fromZ;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public record Shot(Kind kind, Cell origin, List<Target> hits, double damage, int remaining, int range) {
        public Target target() { return hits.getFirst(); }

        public boolean visibleTo(double x, double y, double z) {
            double dx = x - (origin.x() + .5);
            double dy = y - (origin.y() + .5);
            double dz = z - (origin.z() + .5);
            return dx * dx + dy * dy + dz * dz <= squaredLimit(32, x, y, z);
        }
    }

    public record Salvage(Kind kind, Optional<GearRarity> item, int ammo) {}

    Salvage salvage(boolean reclaim) {
        return new Salvage(kind, reclaim ? Optional.of(rarity) : Optional.empty(), ammo);
    }

    public int range() {
        return kind == Kind.TURRET ? 12 + 2 * rarity.ordinal() : 10 + rarity.ordinal();
    }

    public int interval() {
        int ticks = switch (rarity) {
            case COMMON -> 30;
            case UNCOMMON -> 25;
            case RARE -> 20;
            case EPIC -> 17;
            case LEGENDARY -> 15;
        };
        return kind == Kind.TURRET ? ticks : 2 * ticks;
    }

    Weapon fired(long battleId, long now) {
        return new Weapon(kind, rarity, ammo - 1, battleId, now + interval());
    }

    Weapon reload(int count) {
        return new Weapon(kind, rarity, ammo + count, battle, readyAt);
    }

    Weapon waitUntilReady(long battleId, long now) {
        return new Weapon(kind, rarity, ammo, battleId, now + interval());
    }

    Target aim(Cell pos, Set<UUID> enemies, Field field) {
        double limit = squaredLimit(range(), pos.x() + .5, pos.y() + .5, pos.z() + .5);
        double closest = limit;
        Target chosen = null;
        for (var id : enemies) {
            var target = field.target(id);
            if (target == null || !id.equals(target.id())) continue;
            double distance = target.distanceSquared(pos.x() + .5, pos.y() + .5, pos.z() + .5);
            if (!(distance <= limit)) continue;
            if (chosen != null) {
                // Only near ties need an order-independent sum. Even swapping X and Z can round differently.
                int order = Math.abs(distance - closest) <= 4 * (limit - range() * range())
                        ? target.preciseDistanceSquared(pos).compareTo(chosen.preciseDistanceSquared(pos))
                        : Double.compare(distance, closest);
                if (order > 0 || order == 0 && id.compareTo(chosen.id()) >= 0) continue;
            }
            if (!field.visible(pos, target)) continue;
            closest = distance;
            chosen = target;
        }
        return chosen;
    }

    List<Target> hits(Target impact, Set<UUID> enemies, Field field) {
        if (kind == Kind.TURRET) return List.of(impact);
        var hits = new ArrayList<Target>();
        hits.add(impact);
        for (var id : enemies) {
            if (id.equals(impact.id())) continue;
            var target = field.target(id);
            if (target == null || !id.equals(target.id())) continue;
            if (target.distanceSquared(impact.x, impact.y, impact.z) <= squaredLimit(BLAST_RADIUS, impact.x, impact.y, impact.z)
                    && field.exposed(impact, target)) hits.add(target);
        }
        return List.copyOf(hits);
    }
}
