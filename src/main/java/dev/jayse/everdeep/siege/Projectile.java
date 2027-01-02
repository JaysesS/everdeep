package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record Projectile(long battle, Cell origin, Weapon.Kind kind, Vector vector, int range, int remaining,
                         double damage, int age, long lastTick, boolean leaving) {
    public record Point(double x, double y, double z) {
        public static Point center(Cell cell) { return new Point(cell.x() + .5, cell.y() + .5, cell.z() + .5); }

        Point add(Point vector, double scale) {
            return new Point(x + vector.x * scale, y + vector.y * scale, z + vector.z * scale);
        }

        public Vector to(Point other) {
            return new Vector(BigDecimal.valueOf(other.x).subtract(BigDecimal.valueOf(x)),
                    BigDecimal.valueOf(other.y).subtract(BigDecimal.valueOf(y)),
                    BigDecimal.valueOf(other.z).subtract(BigDecimal.valueOf(z)));
        }

        private BigDecimal preciseDistanceSquared(Point other) {
            return to(other).squared();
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

    public record Vector(BigDecimal x, BigDecimal y, BigDecimal z) {
        static Vector scaled(Point point, BigDecimal scale) {
            return new Vector(BigDecimal.valueOf(point.x).multiply(scale),
                    BigDecimal.valueOf(point.y).multiply(scale), BigDecimal.valueOf(point.z).multiply(scale));
        }

        Vector subtract(Vector other) {
            return new Vector(x.subtract(other.x), y.subtract(other.y), z.subtract(other.z));
        }

        BigDecimal dot(Vector other) {
            return x.multiply(other.x).add(y.multiply(other.y)).add(z.multiply(other.z));
        }

        BigDecimal squared() { return dot(this); }

        Point unit() {
            double length = Math.sqrt(squared().doubleValue());
            return new Point(x.doubleValue() / length, y.doubleValue() / length, z.doubleValue() / length);
        }
    }

    // A fraction along the original line. Never round a contact before comparing it with another.
    public record Contact(BigDecimal numerator, BigDecimal denominator) implements Comparable<Contact> {
        public static final Contact START = new Contact(BigDecimal.ZERO, BigDecimal.ONE);
        private static final Contact END = new Contact(BigDecimal.ONE, BigDecimal.ONE);

        private static Contact plane(BigDecimal offset, BigDecimal delta) {
            return delta.signum() > 0 ? new Contact(offset, delta) : new Contact(offset.negate(), delta.negate());
        }

        @Override public int compareTo(Contact other) {
            return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
        }

        public static Contact first(Contact a, Contact b) {
            if (a == null) return b;
            return b != null && b.compareTo(a) < 0 ? b : a;
        }

        private BigDecimal scaled(BigDecimal start, BigDecimal delta) {
            return start.multiply(denominator).add(delta.multiply(numerator));
        }

        private Vector position(Vector start, Vector delta) {
            return new Vector(scaled(start.x, delta.x), scaled(start.y, delta.y), scaled(start.z, delta.z));
        }
    }

    // from and to are for rendering and finding nearby blocks. Clip in coordinates with a common denominator.
    public record Path(Point from, Point to, Vector origin, Vector vector, BigDecimal scale, double travelled,
                       double limit, Purpose purpose) {
        public enum Purpose { AIM, FLIGHT, SPLASH }

        public Path(Point from, Point to) {
            this(from, to, Purpose.SPLASH);
        }

        private Path(Point from, Point to, Purpose purpose) {
            this(from, to, Vector.scaled(from, BigDecimal.ONE), from.to(to), BigDecimal.ONE,
                    0, Double.POSITIVE_INFINITY, purpose);
        }

        public static Path aim(Point from, Point to) { return new Path(from, to, Purpose.AIM); }

        private Contact location(Contact contact) {
            if (contact != Contact.START || travelled == 0) return contact;
            return new Contact(BigDecimal.valueOf(travelled), vector.squared().sqrt(MathContext.DECIMAL128));
        }

        public Point at(Contact contact) {
            var actual = location(contact);
            var point = actual.position(origin, vector);
            var divisor = actual.denominator.multiply(scale);
            return new Point(point.x.divide(divisor, MathContext.DECIMAL128).doubleValue(),
                    point.y.divide(divisor, MathContext.DECIMAL128).doubleValue(),
                    point.z.divide(divisor, MathContext.DECIMAL128).doubleValue());
        }

        private Path splash(Contact hit, Point impact, Point target) {
            var actual = location(hit);
            var start = actual.position(origin, vector);
            var direction = Vector.scaled(target, actual.denominator).subtract(start);
            return new Path(impact, target, start, direction, actual.denominator, 0, Double.POSITIVE_INFINITY, Purpose.SPLASH);
        }

        boolean withinBlast(Contact hit, Point point, Point target) {
            double radius = Weapon.BLAST_RADIUS;
            double difference = point.distanceSquared(target) - radius * radius;
            if (Math.abs(difference) > point.uncertainty(radius)) return difference < 0;
            if (hit == Contact.START) return withinBlastAtStart(target);
            // Multiply both sides by the denominator squared instead of rounding a point on the ray.
            var squared = hit.position(origin, vector).subtract(Vector.scaled(target, hit.denominator)).squared();
            return squared.compareTo(BigDecimal.valueOf(radius).multiply(hit.denominator).pow(2)) <= 0;
        }

        private boolean withinBlastAtStart(Point target) {
            if (travelled == 0) return from.within(target, Weapon.BLAST_RADIUS);
            // Law of cosines. Compare signed squares to avoid rounding the length of the aim vector.
            var pathSquared = vector.squared();
            var offset = Vector.scaled(target, BigDecimal.ONE).subtract(origin);
            var distance = BigDecimal.valueOf(travelled);
            var left = offset.squared().add(distance.pow(2)).subtract(BigDecimal.valueOf(Weapon.BLAST_RADIUS).pow(2));
            var right = vector.dot(offset).multiply(distance).multiply(BigDecimal.valueOf(2));
            if (left.signum() != right.signum()) return left.signum() < right.signum();
            return left.signum() * left.pow(2).multiply(pathSquared).compareTo(right.pow(2)) <= 0;
        }

        // Each bit represents a sign combination of (Z,Y,X) around the ray just beyond the impact.
        private static final int POSITIVE_X = 0b10101010;
        private static final int POSITIVE_Y = 0b11001100;
        private static final int POSITIVE_Z = 0b11110000;
        private static final int ALL_OCTANTS = 0xff;

        public final class Obstacles {
            private int covered;
            private Contact first;

            public void add(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
                var contact = entry(minX, minY, minZ, maxX, maxY, maxZ, this);
                first = Contact.first(first, contact);
            }

            public Contact first() { return first; }
        }

        public Obstacles obstacles() { return new Obstacles(); }

        public Contact entry(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            return entry(minX, minY, minZ, maxX, maxY, maxZ, null);
        }

        // Test the whole line against the box, then clip to this tick's distance.
        private Contact entry(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                              Obstacles obstacles) {
            if (outside(from.x, to.x, minX, maxX) || outside(from.y, to.y, minY, maxY)
                    || outside(from.z, to.z, minZ, maxZ)) return null;
            var interval = new Interval(scale);
            if (!interval.clip(origin.x, vector.x, minX, maxX, POSITIVE_X)
                    || !interval.clip(origin.y, vector.y, minY, maxY, POSITIVE_Y)
                    || !interval.clip(origin.z, vector.z, minZ, maxZ, POSITIVE_Z)) return null;
            if (purpose == Purpose.AIM) return interval.enter.compareTo(Contact.END) <= 0 ? interval.enter : null;
            if (purpose == Purpose.SPLASH) {
                // Allow departure from the starting face, including along it. A later grazing contact blocks.
                if (interval.exit != null && interval.exit.numerator.signum() == 0) return null;
                if (interval.enter == Contact.START && interval.octants != ALL_OCTANTS) {
                    if (obstacles == null) return null;
                    // A shared face is inside a wall only if the boxes together surround the ray.
                    obstacles.covered |= interval.octants;
                    if (obstacles.covered != ALL_OCTANTS) return null;
                }
                return interval.enter.compareTo(Contact.END) <= 0 ? interval.enter : null;
            }
            if (interval.exit != null && compareTravel(interval.exit, travelled) < 0) return null;
            if (compareTravel(interval.enter, limit) > 0) return null;
            // All bodies covering the first point of the step meet the projectile simultaneously.
            return compareTravel(interval.enter, travelled) <= 0 ? Contact.START : interval.enter;
        }

        private int compareTravel(Contact contact, double distance) {
            if (distance == 0) return contact.numerator.signum();
            return vector.squared().multiply(contact.numerator.pow(2))
                    .compareTo(BigDecimal.valueOf(distance).multiply(contact.denominator).pow(2));
        }

        private static boolean outside(double a, double b, double min, double max) {
            double error = 8 * Math.ulp(Math.max(32, Math.max(Math.abs(a), Math.abs(b))));
            return Math.max(a, b) + error < min || Math.min(a, b) - error > max;
        }

        private static final class Interval {
            private final BigDecimal scale;
            private Contact enter = Contact.START;
            private Contact exit;
            private int octants = ALL_OCTANTS;

            Interval(BigDecimal scale) { this.scale = scale; }

            boolean clip(BigDecimal start, BigDecimal delta, double min, double max, int positive) {
                var low = BigDecimal.valueOf(min).multiply(scale).subtract(start);
                var high = BigDecimal.valueOf(max).multiply(scale).subtract(start);
                if (delta.signum() == 0) {
                    if (low.signum() == 0) octants &= positive;
                    if (high.signum() == 0) octants &= ~positive;
                    return low.signum() <= 0 && high.signum() >= 0;
                }
                var near = Contact.plane(delta.signum() > 0 ? low : high, delta);
                if (near.compareTo(enter) > 0) enter = near;
                exit = Contact.first(exit, Contact.plane(delta.signum() > 0 ? high : low, delta));
                return enter.compareTo(exit) <= 0;
            }
        }
    }

    static Projectile launch(long battle, Cell origin, Weapon weapon, Weapon.Target target, int range, double damage, long tick) {
        var start = Point.center(origin);
        var aim = start.distanceSquared(target.center()) == 0 ? new Point(start.x + 1, start.y, start.z) : target.center();
        return new Projectile(battle, origin, weapon.kind(), start.to(aim), range, weapon.ammo(), damage, 0, tick, true);
    }

    Projectile detached() {
        return leaving ? new Projectile(battle, origin, kind, vector, range, remaining, damage, age, lastTick, false) : this;
    }

    boolean inFlight(boolean longShot) {
        if (kind == Weapon.Kind.PUSHER) return false;
        var length = vector.squared();
        return length.signum() > 0 && length.compareTo(BigDecimal.valueOf(range).pow(2)) <= 0
                && age >= 0 && (long) age * kind.speed < range
                // A saved arrow may predate the range bonus even in a world that studied Long shot.
                && range >= kind.range(GearRarity.COMMON, false) && range <= kind.range(GearRarity.LEGENDARY, longShot)
                && remaining >= 0 && remaining < Weapon.CAPACITY && damage > 0 && Double.isFinite(damage);
    }

    Projectile step(long tick, Set<UUID> enemies, Weapon.Field field) {
        var start = Point.center(origin);
        double next = Math.min(range, (age + 1) * kind.speed);
        var direction = vector.unit();
        int travelled = age * kind.speed;
        var path = new Path(start.add(direction, travelled), start.add(direction, next),
                Vector.scaled(start, BigDecimal.ONE), vector, BigDecimal.ONE, travelled, next, Path.Purpose.FLIGHT);
        var earliest = field.obstruction(leaving ? origin : null, path);
        Weapon.Target directHit = null;
        for (var id : enemies) {
            var target = field.target(id);
            if (target == null || !target.id().equals(id)) continue;
            var entry = target.entry(path);
            if (entry == null) continue;
            int order = earliest == null ? -1 : entry.compareTo(earliest);
            if (order < 0 || order == 0 && directHit != null && id.compareTo(directHit.id()) < 0) {
                directHit = target;
                earliest = entry;
            }
        }
        boolean collided = earliest != null;
        var point = collided ? path.at(earliest) : path.to();
        field.fly(kind, new Path(path.from(), point));
        if (!collided && next < range) {
            return new Projectile(battle, origin, kind, vector, range, remaining, damage, age + 1, tick, false);
        }
        var hits = collided ? victims(path, earliest, point, directHit, enemies, field) : List.<Weapon.Target>of();
        field.hit(new Weapon.Shot(kind, origin, point, collided && directHit == null, hits, damage, remaining, range));
        return null;
    }

    private List<Weapon.Target> victims(Path path, Contact hit, Point impact, Weapon.Target directHit,
                                        Set<UUID> enemies, Weapon.Field field) {
        var hits = new ArrayList<Weapon.Target>();
        if (directHit != null) hits.add(directHit);
        if (kind == Weapon.Kind.LAUNCHER) {
            for (var id : enemies) {
                if (directHit != null && id.equals(directHit.id())) continue;
                var target = field.target(id);
                if (target == null || !id.equals(target.id())) continue;
                if (!path.withinBlast(hit, impact, target.center())) continue;
                if (field.obstruction(null, path.splash(hit, impact, target.center())) == null) hits.add(target);
            }
        }
        return List.copyOf(hits);
    }
}
