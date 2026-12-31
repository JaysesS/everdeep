package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class Breach {
    private static final int DAMAGE = 5;

    public record Blow(UUID enemy, Cell part) {}

    public interface Trace {
        Cell first(double x, double y, double z, double endX, double endZ);
    }

    static Optional<Blow> obstacle(Assault mob, Cell goal, double width, double height, Trace trace, World world) {
        double dx = goal.x() + 0.5 - mob.x();
        double dz = goal.z() + 0.5 - mob.z();
        double distance = Math.hypot(dx, dz);
        if (distance == 0) return Optional.empty();
        double reach = Math.min(distance, CoreAttack.REACH);
        double edge = width / 2 - 0.001;
        // Check the center first so a group facing a wall concentrates on the same opening.
        for (double offset : new double[]{0, -edge, edge}) {
            double x = mob.x() - offset * dz / distance;
            double z = mob.z() + offset * dx / distance;
            int slices = (int) Math.ceil(height * 2);
            for (int i = 0; i <= slices; i++) {
                double y = mob.y() + 0.001 + (height - 0.002) * i / slices;
                var part = trace.first(x, y, z, x + reach * dx / distance, z + reach * dz / distance);
                if (part == null) continue;
                var block = world.block(part);
                if (block == null || block.strength == 0) return Optional.empty();
                return Optional.of(new Blow(mob.enemy(), part));
            }
        }
        return Optional.empty();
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
        void cracks(Cell part, int stage);
        boolean removeWithoutDrops(Cell part);
    }

    public record Damage(Block block, int remaining) {
        public int stage() {
            return (int) (10L * (block.strength - remaining) / block.strength);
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

    void clear() {
        damaged.clear();
    }

    int remaining(Cell part, Block block) {
        var previous = damaged.get(part);
        return previous != null && previous.block.equals(block) ? previous.remaining : block.strength;
    }

    boolean replaced(Cell part, World world) {
        if (damaged.remove(part) == null) return false;
        world.cracks(part, -1);
        return true;
    }

    void hit(Cell part, Block block, int attackers, World world) {
        if (!block.equals(world.block(part))) return;
        int left = remaining(part, block) - attackers * DAMAGE;
        if (left <= 0) {
            if (world.removeWithoutDrops(part)) replaced(part, world);
            return;
        }
        var result = new Damage(block, left);
        damaged.put(part, result);
        world.cracks(part, result.stage());
    }
}
