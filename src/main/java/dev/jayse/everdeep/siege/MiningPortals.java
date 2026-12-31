package dev.jayse.everdeep.siege;

import java.util.LinkedHashMap;
import java.util.Map;

public final class MiningPortals {
    public enum Part {
        OBSIDIAN, NETHER, EYE_EAST, EYE_WEST, EYE_SOUTH, EYE_NORTH, END
    }

    public record Platform(Cell exit, Site site, DrillRelocation.Site drills) {
        public Platform(Cell exit, Site site) { this(exit, site, null); }
    }

    public interface Site {
        boolean inside(Cell cell);
        boolean matches(Cell cell, Part part);
        boolean place(Cell cell, Part part);
    }

    public static final int WEST = 5;
    public static final int EAST = 7;
    public static final int DEPTH = 2;
    public static final int HEIGHT = 4;

    private static final Map<Cell, Part> PAIR = layout();

    private static Map<Cell, Part> layout() {
        var pair = new LinkedHashMap<Cell, Part>();
        for (int z = -2; z <= 1; z++) {
            for (int y = -1; y <= 3; y++) {
                if (z == -2 || z == 1 || y == -1 || y == 3) pair.put(new Cell(-4, y, z), Part.OBSIDIAN);
            }
        }
        for (int n = -1; n <= 1; n++) {
            pair.put(new Cell(3, 0, n), Part.EYE_EAST);
            pair.put(new Cell(7, 0, n), Part.EYE_WEST);
            pair.put(new Cell(5 + n, 0, -2), Part.EYE_SOUTH);
            pair.put(new Cell(5 + n, 0, 2), Part.EYE_NORTH);
        }
        for (int y = 0; y < 3; y++) {
            for (int z = -1; z <= 0; z++) pair.put(new Cell(-4, y, z), Part.NETHER);
        }
        for (int x = 4; x <= 6; x++) {
            for (int z = -1; z <= 1; z++) pair.put(new Cell(x, 0, z), Part.END);
        }
        return pair;
    }

    private static Part partAt(Cell exit, Cell pos) {
        return PAIR.get(new Cell(pos.x() - exit.x(), pos.y() - exit.y(), pos.z() - exit.z()));
    }

    public static boolean frame(Cell exit, Cell pos) {
        return partAt(exit, pos) == Part.OBSIDIAN;
    }

    static boolean clear(Cell exit, Cell feet) {
        return partAt(exit, feet) == null && partAt(exit, new Cell(feet.x(), feet.y() + 1, feet.z())) == null;
    }

    public static boolean repair(Cell exit, Site site) {
        boolean ready = true;
        for (var entry : PAIR.entrySet()) {
            var offset = entry.getKey();
            var cell = new Cell(exit.x() + offset.x(), exit.y() + offset.y(), exit.z() + offset.z());
            if (!site.inside(cell)) {
                ready = false;
                continue;
            }
            var part = entry.getValue();
            if (!site.matches(cell, part) && !site.place(cell, part)) ready = false;
        }
        return ready;
    }
}
