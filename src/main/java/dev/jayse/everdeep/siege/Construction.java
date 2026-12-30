package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

public final class Construction {
    private final Map<Cell, String> marks;
    private Cell demolishing;

    public Construction() {
        this(Map.of());
    }

    public Construction(Map<Cell, String> saved) {
        marks = new HashMap<>(saved);
    }

    public Map<Cell, String> snapshot() {
        return Map.copyOf(marks);
    }

    public record Placement(Cell part, String before, String requested) {
        public boolean confirm(Construction construction, String actual) {
            if (before.equals(actual) || !requested.equals(actual)) return false;
            construction.placed(part, actual);
            return true;
        }
    }

    public void placed(Cell part, String block) {
        marks.put(part, block);
    }

    public void landed(Cell part, String carried, String actual) {
        if (!carried.isEmpty() && carried.equals(actual)) placed(part, actual);
        else replaced(part);
    }

    public boolean replaced(Cell part) {
        return marks.remove(part) != null;
    }

    public boolean push(Cell from, String block, Construction destination, Cell to) {
        if (!block.equals(marks.remove(from))) return false;
        destination.placed(to, block);
        return true;
    }

    public String falling(Cell part, String block) {
        return matches(part, block) ? block : "";
    }

    public boolean matches(Cell part, String block) {
        return block.equals(marks.get(part));
    }

    public Set<Cell> losses(Cell center, Function<Cell, String> actual) {
        var lost = new HashSet<Cell>();
        marks.forEach((part, block) -> {
            if (inside(center, part) && block.equals(actual.apply(part))) lost.add(part);
        });
        return lost;
    }

    public interface Demolition {
        String block(Cell part);
        Cell chestPartner(Cell part);
        void makeSingle(Cell partner);
        Cell extendedHead(Cell base);
        void discardStorage(Cell part);
        void removeWithoutDrops(Cell part);
    }

    public boolean allowRemovalCallback(Cell part) {
        return !part.equals(demolishing);
    }

    public void demolish(Cell center, Demolition world) {
        for (var part : losses(center, world::block)) {
            var marked = marks.get(part);
            if (marked == null || !marked.equals(world.block(part))) continue;
            var partner = world.chestPartner(part);
            if (partner != null && part.equals(world.chestPartner(partner))
                    && marked.equals(world.block(partner))) world.makeSingle(partner);
            var head = world.extendedHead(part);
            demolishing = part;
            try {
                world.discardStorage(part);
                world.removeWithoutDrops(part);
                replaced(part);
            } finally {
                demolishing = null;
            }
            // Breaking a head first would cause its attached base to drop an item.
            if (head != null && inside(center, head)) {
                world.discardStorage(head);
                world.removeWithoutDrops(head);
            }
        }
    }

    public static boolean inside(Cell center, Siege.Dimension world, double x, double y, double z) {
        if (world != Siege.Dimension.OVERWORLD) return false;
        double dx = x - (center.x() + 0.5);
        double dy = y - (center.y() + 0.5);
        double dz = z - (center.z() + 0.5);
        return dx * dx + dy * dy + dz * dz <= Siege.BASE_RADIUS * Siege.BASE_RADIUS;
    }

    public static boolean inside(Cell center, Cell part) {
        long x = (long) center.x() - part.x();
        long y = (long) center.y() - part.y();
        long z = (long) center.z() - part.z();
        return x * x + y * y + z * z <= Siege.BASE_RADIUS * Siege.BASE_RADIUS;
    }
}
