package dev.jayse.everdeep.siege;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.function.Function;

public final class Isolation {
    public enum Space {
        INTERIOR, WALL, ACCESSIBLE, UNKNOWN;

        public static Space block(float hardness, boolean full) {
            return hardness < 0 && full ? WALL : INTERIOR;
        }
    }

    private Isolation() {}

    // Players can dig through ordinary blocks. Only an entirely closed, unbreakable
    // shell proves that the group cannot reach this enemy. Look upward first.
    static boolean sealed(Assault mob, Function<Cell, Space> inspect) {
        var seen = new HashSet<Cell>();
        var pending = new ArrayDeque<Cell>();
        var start = new Cell((int) Math.floor(mob.x()), (int) Math.floor(mob.y()), (int) Math.floor(mob.z()));
        pending.push(start);
        while (!pending.isEmpty()) {
            var part = pending.pop();
            if (!seen.add(part)) continue;
            var space = inspect.apply(part);
            if (space == Space.WALL) {
                if (part.equals(start)) return false;
                continue;
            }
            if (space != Space.INTERIOR) return false;
            pending.push(part.offset(0, -1, 0));
            pending.push(part.offset(-1, 0, 0));
            pending.push(part.offset(1, 0, 0));
            pending.push(part.offset(0, 0, -1));
            pending.push(part.offset(0, 0, 1));
            pending.push(part.offset(0, 1, 0));
        }
        return true;
    }
}
