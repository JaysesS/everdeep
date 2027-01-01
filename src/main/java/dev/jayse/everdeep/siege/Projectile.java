package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record Projectile(long battle, Cell origin, Weapon.Kind kind, Point aim, int range, int remaining,
                         double damage, int age, long lastTick, boolean leaving) {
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

    // A fraction along the original line. Never round a contact before comparing it with another.
    public record Contact(BigDecimal numerator, BigDecimal denominator) implements Comparable<Contact> {
        public static final Contact START = new Contact(BigDecimal.ZERO, BigDecimal.ONE);
        private static final Contact END = new Contact(BigDecimal.ONE, BigDecimal.ONE);

        private static Contact plane(double start, double aim, double boundary) {
            var a = BigDecimal.valueOf(start);
            var b = BigDecimal.valueOf(aim);
            var c = BigDecimal.valueOf(boundary);
            return aim > start ? new Contact(c.subtract(a), b.subtract(a)) : new Contact(a.subtract(c), a.subtract(b));
        }

        @Override public int compareTo(Contact other) {
            return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
        }

        public static Contact first(Contact a, Contact b) {
            if (a == null) return b;
            return b != null && b.compareTo(a) < 0 ? b : a;
        }

        private double coordinate(double start, double aim) {
            var a = BigDecimal.valueOf(start);
            var delta = BigDecimal.valueOf(aim).subtract(a);
            return a.multiply(denominator).add(delta.multiply(numerator))
                    .divide(denominator, MathContext.DECIMAL128).doubleValue();
        }
    }

    public record Path(Point from, Point to, Point origin, Point aim, double travelled, double limit) {
        public Path(Point from, Point to) { this(from, to, from, to, 0, Double.POSITIVE_INFINITY); }

        public Point at(Contact contact) {
            return new Point(contact.coordinate(origin.x, aim.x), contact.coordinate(origin.y, aim.y),
                    contact.coordinate(origin.z, aim.z));
        }

        // Test the whole line against the box, then clip to this tick's distance.
        public Contact entry(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            if (outside(from.x, to.x, minX, maxX) || outside(from.y, to.y, minY, maxY)
                    || outside(from.z, to.z, minZ, maxZ)) return null;
            var interval = new Interval();
            if (!interval.clip(origin.x, aim.x, minX, maxX) || !interval.clip(origin.y, aim.y, minY, maxY)
                    || !interval.clip(origin.z, aim.z, minZ, maxZ)) return null;
            if (limit == Double.POSITIVE_INFINITY) {
                return interval.enter.compareTo(Contact.END) <= 0 ? interval.enter : null;
            }
            if (interval.exit != null && compareTravel(interval.exit, travelled) <= 0) return null;
            if (compareTravel(interval.enter, limit) > 0) return null;
            if (compareTravel(interval.enter, travelled) >= 0) return interval.enter;
            // A new obstruction already covers the start of this step.
            var fraction = travelled / Math.sqrt(origin.distanceSquared(aim));
            return new Contact(BigDecimal.valueOf(fraction), BigDecimal.ONE);
        }

        private int compareTravel(Contact contact, double distance) {
            if (distance == 0) return contact.numerator.signum();
            return origin.preciseDistanceSquared(aim).multiply(contact.numerator.pow(2))
                    .compareTo(BigDecimal.valueOf(distance).multiply(contact.denominator).pow(2));
        }

        private static boolean outside(double a, double b, double min, double max) {
            double error = 8 * Math.ulp(Math.max(32, Math.max(Math.abs(a), Math.abs(b))));
            return Math.max(a, b) + error < min || Math.min(a, b) - error > max;
        }

        private static final class Interval {
            private Contact enter = Contact.START;
            private Contact exit;

            boolean clip(double start, double aim, double min, double max) {
                if (start == aim) return start >= min && start <= max;
                var near = Contact.plane(start, aim, aim > start ? min : max);
                if (near.compareTo(enter) > 0) enter = near;
                exit = Contact.first(exit, Contact.plane(start, aim, aim > start ? max : min));
                return exit.numerator.signum() > 0 && enter.compareTo(exit) <= 0;
            }
        }
    }

    static Projectile launch(long battle, Cell origin, Weapon weapon, Weapon.Target target, double damage, long tick) {
        var start = Point.center(origin);
        var aim = start.distanceSquared(target.center()) == 0 ? new Point(start.x + 1, start.y, start.z) : target.center();
        return new Projectile(battle, origin, weapon.kind(), aim, weapon.range(), weapon.ammo(), damage, 0, tick, true);
    }

    Projectile detached() {
        return leaving ? new Projectile(battle, origin, kind, aim, range, remaining, damage, age, lastTick, false) : this;
    }

    boolean inFlight() {
        var start = Point.center(origin);
        return start.within(aim, range) && start.distanceSquared(aim) > 0 && age >= 0 && (long) age * kind.speed < range
                && range >= kind.range(GearRarity.COMMON) && range <= kind.range(GearRarity.LEGENDARY)
                && remaining >= 0 && remaining < Weapon.CAPACITY && damage > 0 && Double.isFinite(damage);
    }

    Projectile step(long tick, Set<UUID> enemies, Weapon.Field field) {
        var start = Point.center(origin);
        double next = Math.min(range, (age + 1) * kind.speed);
        var direction = start.towards(aim);
        int travelled = age * kind.speed;
        var path = new Path(start.add(direction, travelled), start.add(direction, next), start, aim, travelled, next);
        var first = field.obstruction(leaving ? origin : null, path);
        Weapon.Target contact = null;
        for (var id : enemies) {
            var target = field.target(id);
            if (target == null || !target.id().equals(id)) continue;
            var entry = target.entry(path);
            if (entry == null) continue;
            int order = first == null ? -1 : entry.compareTo(first);
            if (order < 0 || order == 0 && contact != null && id.compareTo(contact.id()) < 0) {
                contact = target;
                first = entry;
            }
        }
        boolean collided = first != null;
        var point = collided ? path.at(first) : path.to();
        field.fly(kind, new Path(path.from(), point));
        if (!collided && next < range) {
            return new Projectile(battle, origin, kind, aim, range, remaining, damage, age + 1, tick, false);
        }
        // A rounded intersection may be just inside the wall. Trace the splash from the incoming side.
        var outside = collided && contact == null ? new Point(Math.nextAfter(point.x, start.x),
                Math.nextAfter(point.y, start.y), Math.nextAfter(point.z, start.z)) : point;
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
                if (field.obstruction(null, new Path(outside, target.center())) == null) hits.add(target);
            }
        }
        return List.copyOf(hits);
    }
}
