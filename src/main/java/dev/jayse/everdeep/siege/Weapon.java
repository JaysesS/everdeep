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
        Point center() { return new Point(x, y, z); }
    }

    record Point(double x, double y, double z) {
        static Point center(Cell pos) { return new Point(pos.x() + .5, pos.y() + .5, pos.z() + .5); }

        private BigDecimal preciseDistanceSquared(Point other) {
            return BigDecimal.valueOf(x).subtract(BigDecimal.valueOf(other.x)).pow(2)
                    .add(BigDecimal.valueOf(y).subtract(BigDecimal.valueOf(other.y)).pow(2))
                    .add(BigDecimal.valueOf(z).subtract(BigDecimal.valueOf(other.z)).pow(2));
        }

        double distanceSquared(Point other) {
            double dx = x - other.x;
            double dy = y - other.y;
            double dz = z - other.z;
            return dx * dx + dy * dy + dz * dz;
        }

        // Cover both endpoints, three axes and rounding in the sum. This only selects the exact comparison.
        private double uncertainty(double radius) {
            double scale = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) + radius;
            return 16 * Math.ulp(scale) * radius;
        }

        boolean within(Point other, double radius) {
            double difference = distanceSquared(other) - radius * radius;
            if (Math.abs(difference) > uncertainty(radius)) return difference < 0;
            return Double.isFinite(difference)
                    && preciseDistanceSquared(other).compareTo(BigDecimal.valueOf(radius).pow(2)) <= 0;
        }

        int compareDistance(Point a, Point b, double range) {
            double difference = distanceSquared(a) - distanceSquared(b);
            if (Math.abs(difference) > 2 * uncertainty(range)) return Double.compare(difference, 0);
            return preciseDistanceSquared(a).compareTo(preciseDistanceSquared(b));
        }
    }

    public record Shot(Kind kind, Cell origin, List<Target> hits, double damage, int remaining, int range) {
        public Target target() { return hits.getFirst(); }

        public boolean visibleTo(double x, double y, double z) {
            return Point.center(origin).within(new Point(x, y, z), 32);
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
        var start = Point.center(pos);
        Target chosen = null;
        for (var id : enemies) {
            var target = field.target(id);
            if (target == null || !id.equals(target.id())) continue;
            if (!start.within(target.center(), range())) continue;
            if (chosen != null) {
                int order = start.compareDistance(target.center(), chosen.center(), range());
                if (order > 0 || order == 0 && id.compareTo(chosen.id()) >= 0) continue;
            }
            if (!field.visible(pos, target)) continue;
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
            if (impact.center().within(target.center(), BLAST_RADIUS)
                    && field.exposed(impact, target)) hits.add(target);
        }
        return List.copyOf(hits);
    }
}
