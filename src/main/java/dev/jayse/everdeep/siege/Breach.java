package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class Breach {
    static final int DAMAGE = 5;
    private static final double CONTACT_TOLERANCE = 1.0e-9;

    static boolean before(double contact, double limit) {
        return contact < limit - CONTACT_TOLERANCE;
    }

    public record Blow(UUID enemy, Cell part) {}

    public record Shape(Cell part, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        private double distance(Assault mob) {
            double gapX = mob.x() - Math.clamp(mob.x(), minX, maxX);
            double gapZ = mob.z() - Math.clamp(mob.z(), minZ, maxZ);
            return Math.hypot(gapX, gapZ);
        }

        // Sweep the body horizontally. Contact on both axes must overlap in time.
        double contact(Assault mob, double radius, double height, double dx, double dz) {
            if (maxY <= mob.y() || minY >= mob.y() + height) return Double.POSITIVE_INFINITY;
            double x0 = minX - radius - mob.x(), x1 = maxX + radius - mob.x();
            double z0 = minZ - radius - mob.z(), z1 = maxZ + radius - mob.z();
            if (dx == 0 && (x0 >= 0 || x1 <= 0) || dz == 0 && (z0 >= 0 || z1 <= 0)) return Double.POSITIVE_INFINITY;
            double start = 0;
            double end = 1;
            if (dx != 0) {
                start = Math.max(start, (dx > 0 ? x0 : x1) / dx);
                end = Math.min(end, (dx > 0 ? x1 : x0) / dx);
            }
            if (dz != 0) {
                start = Math.max(start, (dz > 0 ? z0 : z1) / dz);
                end = Math.min(end, (dz > 0 ? z1 : z0) / dz);
            }
            return before(start, end) ? start : Double.POSITIVE_INFINITY;
        }
    }

    public interface Trace {
        List<Shape> collisions(double dx, double dz);
    }

    static Optional<Cell> barrier(Assault mob, Cell goal, double width, double height, Trace trace) {
        double dx = goal.x() + 0.5 - mob.x();
        double dz = goal.z() + 0.5 - mob.z();
        double distance = Math.hypot(dx, dz);
        if (distance == 0) return Optional.empty();
        double scale = Math.min(1, CoreAttack.REACH / distance);
        dx *= scale;
        dz *= scale;
        double first = Double.POSITIVE_INFINITY;
        Shape nearest = null;
        for (var shape : trace.collisions(dx, dz)) {
            double contact = shape.contact(mob, width / 2, height, dx, dz);
            if (!Double.isFinite(contact)) continue;
            boolean tied = Math.abs(contact - first) <= CONTACT_TOLERANCE;
            if (nearest == null || before(contact, first) || tied && shape.distance(mob) < nearest.distance(mob)) {
                first = contact;
                nearest = shape;
            }
        }
        if (nearest == null || nearest.distance(mob) > CoreAttack.REACH) return Optional.empty();
        return Optional.of(nearest.part);
    }

    public record Block(String id, int strength) {
        public static Block of(String id, float hardness) {
            if (hardness < 0) return new Block(id, 0);
            if ("minecraft:obsidian".equals(id)) return new Block(id, 200);
            return new Block(id, Math.max(1, (int) Math.ceil(hardness * 20)));
        }
    }

    public interface World {
        Block block(Cell part);
        default boolean upperDoor(Cell part) { return false; }
        void damaged(Cell part, Damage damage);
        void clearDamage(Cell part);
        boolean removeWithoutDrops(Cell part);
    }

    static Cell base(Cell part, World world) {
        return world.upperDoor(part) ? new Cell(part.x(), part.y() - 1, part.z()) : part;
    }

    public record Damage(Block block, int remaining, long tick, Set<UUID> attackers) {
        public Damage {
            attackers = Set.copyOf(attackers);
        }

        public Damage(Block block, int remaining) {
            this(block, remaining, CoreAttack.NEVER_HIT, Set.of());
        }

        // Older saves recorded the reward but still priced a marked wall at its base strength.
        public Damage on(Block actual) {
            if (block.equals(actual)) return this;
            if (actual == null || !block.id.equals(actual.id) || actual.strength < block.strength) return null;
            int lost = block.strength - remaining;
            return new Damage(actual, actual.strength - lost, tick, attackers);
        }

        private Damage combine(Damage other) {
            long latest = Math.max(tick, other.tick);
            var group = new HashSet<UUID>();
            if (tick == latest) group.addAll(attackers);
            if (other.tick == latest) group.addAll(other.attackers);
            // Loading an older game must not destroy a door without a new hit.
            int left = Math.max(1, remaining - (block.strength - other.remaining));
            return new Damage(block, left, latest, group);
        }
    }

    private final Map<Cell, Damage> damaged = new HashMap<>();

    Map<Cell, Damage> snapshot() {
        return Map.copyOf(damaged);
    }

    void restore(Cell part, Damage damage) {
        if (damage.remaining > 0 && damage.remaining < damage.block.strength && !damage.block.id.isBlank()) {
            damaged.put(part, damage);
        }
    }

    // Older format 9 games could store one damage entry per half of the same door.
    boolean restoreDoors(World world) {
        boolean changed = false;
        for (var upper : damaged.keySet().stream().filter(world::upperDoor).toList()) {
            var top = damaged.get(upper);
            if (!top.block.equals(world.block(upper))) continue;
            var base = base(upper, world);
            var bottom = damaged.get(base);
            damaged.remove(upper);
            damaged.put(base, bottom == null || !top.block.equals(bottom.block) ? top : top.combine(bottom));
            changed = true;
        }
        return changed;
    }

    void clear() {
        damaged.clear();
    }

    int remaining(Cell part, Block block) {
        var previous = damaged.get(part);
        var current = previous == null ? null : previous.on(block);
        return current != null ? current.remaining : block.strength;
    }

    boolean replaced(Cell part, World world) {
        if (damaged.remove(part) == null) return false;
        world.clearDamage(part);
        return true;
    }

    boolean continuing(Blow blow, long tick, World world) {
        var previous = damaged.get(blow.part);
        return previous != null && previous.tick == tick - CoreAttack.INTERVAL
                && previous.attackers.contains(blow.enemy) && previous.on(world.block(blow.part)) != null;
    }

    void hit(Cell part, Block block, long tick, Set<UUID> attackers, World world) {
        if (!block.equals(world.block(part))) return;
        int left = remaining(part, block) - attackers.size() * DAMAGE;
        if (left <= 0) {
            if (world.removeWithoutDrops(part)) replaced(part, world);
            return;
        }
        var result = new Damage(block, left, tick, attackers);
        damaged.put(part, result);
        world.damaged(part, result);
    }
}
