package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record Projectile(long battle, Cell origin, Weapon.Kind kind, Point direction, int range, int remaining,
                         double damage, int age, long lastTick) {
    public record Point(double x, double y, double z) {
        public static Point center(Cell cell) { return new Point(cell.x() + .5, cell.y() + .5, cell.z() + .5); }

        Point add(Point vector, double scale) {
            return new Point(x + vector.x * scale, y + vector.y * scale, z + vector.z * scale);
        }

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

        Point towards(Point goal) {
            double distance = Math.sqrt(distanceSquared(goal));
            if (distance == 0) return new Point(1, 0, 0);
            return new Point((goal.x - x) / distance, (goal.y - y) / distance, (goal.z - z) / distance);
        }
    }

    public record Path(Point from, Point to) {
        Point at(double fraction) {
            return new Point(from.x + (to.x - from.x) * fraction, from.y + (to.y - from.y) * fraction,
                    from.z + (to.z - from.z) * fraction);
        }

        // First intersection on [0,1]. Starting on a face and moving out of the box is clear.
        public double entry(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            double dx = to.x - from.x;
            double dy = to.y - from.y;
            double dz = to.z - from.z;
            double enter = Math.max(0, Math.max(near(from.x, dx, minX, maxX),
                    Math.max(near(from.y, dy, minY, maxY), near(from.z, dz, minZ, maxZ))));
            double exit = Math.min(1, Math.min(far(from.x, dx, minX, maxX),
                    Math.min(far(from.y, dy, minY, maxY), far(from.z, dz, minZ, maxZ))));
            return exit > 0 && enter <= exit ? enter : Double.POSITIVE_INFINITY;
        }

        private static double near(double start, double delta, double min, double max) {
            if (delta == 0) return start < min || start > max ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
            return ((delta > 0 ? min : max) - start) / delta;
        }

        private static double far(double start, double delta, double min, double max) {
            return delta == 0 ? Double.POSITIVE_INFINITY : ((delta > 0 ? max : min) - start) / delta;
        }
    }

    static Projectile launch(long battle, Cell origin, Weapon weapon, Weapon.Target target, double damage, long tick) {
        var direction = Point.center(origin).towards(target.center());
        return new Projectile(battle, origin, weapon.kind(), direction, weapon.range(), weapon.ammo(), damage, 0, tick);
    }

    boolean inFlight() {
        double lengthSquared = direction.distanceSquared(new Point(0, 0, 0));
        return Math.abs(lengthSquared - 1) < 1e-10 && age >= 0 && (long) age * kind.speed < range
                && range >= kind.range(GearRarity.COMMON) && range <= kind.range(GearRarity.LEGENDARY)
                && remaining >= 0 && remaining < Weapon.CAPACITY && damage > 0 && Double.isFinite(damage);
    }

    Projectile step(long tick, Set<UUID> enemies, Weapon.Field field) {
        var start = Point.center(origin);
        double next = Math.min(range, (age + 1) * kind.speed);
        var path = new Path(start.add(direction, age * kind.speed), start.add(direction, next));
        double first = field.obstruction(age == 0 ? origin : null, path);
        Weapon.Target contact = null;
        for (var id : enemies) {
            var target = field.target(id);
            if (target == null || !target.id().equals(id)) continue;
            double entry = target.entry(path);
            if (entry < first || entry == first && contact != null && id.compareTo(contact.id()) < 0) {
                contact = target;
                first = entry;
            }
        }
        boolean collided = first <= 1;
        var point = collided ? path.at(first) : path.to();
        field.fly(kind, new Path(path.from(), point));
        if (!collided && next < range) {
            return new Projectile(battle, origin, kind, direction, range, remaining, damage, age + 1, tick);
        }
        // A rounded intersection may be just inside the wall. Trace the splash from the incoming side.
        var outside = collided && contact == null && first > 0 ? path.at(Math.nextDown(first)) : point;
        var hits = collided ? victims(point, outside, contact, enemies, field) : List.<Weapon.Target>of();
        field.hit(new Weapon.Shot(kind, origin, point, collided && contact == null, hits, damage, remaining, range));
        return null;
    }

    private List<Weapon.Target> victims(Point impact, Point outside, Weapon.Target contact, Set<UUID> enemies,
                                        Weapon.Field field) {
        var hits = new ArrayList<Weapon.Target>();
        if (contact != null) hits.add(contact);
        if (kind == Weapon.Kind.LAUNCHER) {
            for (var id : enemies) {
                if (contact != null && id.equals(contact.id())) continue;
                var target = field.target(id);
                if (target == null || !id.equals(target.id())) continue;
                if (!impact.within(target.center(), Weapon.BLAST_RADIUS)) continue;
                if (field.obstruction(null, new Path(outside, target.center())) > 1) hits.add(target);
            }
        }
        return List.copyOf(hits);
    }
}
