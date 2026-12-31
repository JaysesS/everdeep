package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public record Traps(Predicate<Cell> visible, double seconds) {
    public static final Traps NONE = new Traps(cell -> false, 0);

    public static Traps forEnemy(Wave.Enemy enemy, Predicate<Cell> visible) {
        return enemy == Wave.Enemy.SKELETON ? new Traps(visible, 4) : NONE;
    }

    boolean crosses(Cell from, Cell to) {
        if (seconds == 0) return false;
        if (visible.test(to)) return true;
        // Navigation gives the landing cell. The skeleton enters the column before it falls.
        for (int y = from.y(); y > to.y(); y--) {
            if (visible.test(new Cell(to.x(), y, to.z()))) return true;
        }
        // A skeleton's body also enters both adjacent cells on a diagonal step.
        return Math.abs(to.x() - from.x()) == 1 && Math.abs(to.z() - from.z()) == 1
                && (visible.test(new Cell(from.x(), from.y(), to.z()))
                || visible.test(new Cell(to.x(), from.y(), from.z())));
    }

    boolean crosses(Cell from, List<Cell> steps) {
        for (var to : steps) {
            if (crosses(from, to)) return true;
            from = to;
        }
        return false;
    }

    public ToDoubleFunction<Route> from(Cell start) {
        if (seconds == 0) return Route::walkingSeconds;
        return route -> route.walkingSeconds() + (crosses(start, route.steps()) ? seconds : 0);
    }
}
