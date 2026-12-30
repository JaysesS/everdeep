package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

public final class Construction {
    private final Map<Cell, String> marks;

    public Construction() {
        this(Map.of());
    }

    public Construction(Map<Cell, String> saved) {
        marks = new HashMap<>(saved);
    }

    public Map<Cell, String> snapshot() {
        return Map.copyOf(marks);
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

    public boolean take(Cell part, String block) {
        return block.equals(marks.remove(part));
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

    public void demolish(Cell center, Function<Cell, String> actual, Consumer<Cell> removeWithoutDrops) {
        for (var part : losses(center, actual)) {
            var marked = marks.get(part);
            if (marked != null && marked.equals(actual.apply(part))) {
                removeWithoutDrops.accept(part);
                replaced(part);
            }
        }
    }

    public static boolean inside(Cell center, Cell part) {
        long x = (long) center.x() - part.x();
        long y = (long) center.y() - part.y();
        long z = (long) center.z() - part.z();
        return x * x + y * y + z * z <= Siege.BASE_RADIUS * Siege.BASE_RADIUS;
    }
}
