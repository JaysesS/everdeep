package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.Predicate;

// Compare crossings of the nearest barrier, not every possible breach in the base.
public record Approach(Assault mob, Cell core, Cell start, Cell first, double speed) {
    public interface Ground {
        List<Cell> steps(Cell from);
        List<Cell> barriers(Cell from, Cell ahead);
    }

    public Optional<Cell> sideContact(Cell ahead, double width, double height, Breach.Trace trace) {
        return Breach.barrier(mob, beyond(ahead), width, height, trace)
                .filter(hit -> hit.x() == ahead.x() && hit.z() == ahead.z());
    }

    private Cell beyond(Cell ahead) {
        return new Cell(2 * ahead.x() - start.x(), ahead.y(), 2 * ahead.z() - start.z());
    }

    public List<Cell> barriersFromStart(Cell ahead, double width, double height, Breach.Trace trace) {
        boolean direct = ahead.equals(first);
        var contact = direct ? first : sideContact(ahead, width, height, trace).orElse(null);
        if (contact == null || contact.isPartOfCore(core)) return List.of();
        var target = direct ? core : beyond(ahead);
        double dx = target.x() + 0.5 - mob.x();
        double dz = target.z() + 0.5 - mob.z();
        boolean alongX = alongX();
        double delta = alongX ? dx : dz;
        // Stop once the back of the body has crossed the row, or at the core.
        int row = alongX ? ahead.x() : ahead.z();
        double farEdge = delta > 0 ? row + 1 + width / 2 : row - width / 2;
        double scale = delta == 0 ? 1 : Math.max(0, (farEdge - (alongX ? mob.x() : mob.z())) / delta);
        if (direct) scale = Math.min(1, scale);
        dx *= scale;
        dz *= scale;
        var parts = new ArrayList<Cell>();
        var shapes = trace.collisions(dx, dz);
        double reachedCore = Double.POSITIVE_INFINITY;
        for (var shape : shapes) {
            if (shape.part().isPartOfCore(core)) {
                reachedCore = Math.min(reachedCore, shape.contact(mob, width / 2, height, dx, dz));
            }
        }
        for (var shape : shapes) {
            var part = shape.part();
            if ((alongX ? part.x() : part.z()) != row || parts.contains(part)) continue;
            if (!Breach.before(shape.contact(mob, width / 2, height, dx, dz), reachedCore)) continue;
            if (part.equals(contact)) parts.addFirst(part);
            else parts.add(part);
        }
        return !parts.isEmpty() && parts.getFirst().equals(contact) ? parts : List.of();
    }

    public Route.Options survey(Ground ground, Predicate<Cell> visible) {
        return survey(ground, visible, Traps.NONE);
    }

    public Route.Options survey(Ground ground, Predicate<Cell> visible, Traps traps) {
        return survey(ground, visible, traps, null);
    }

    public Route.Options survey(Ground ground, Predicate<Cell> visible, Traps traps, Route construction) {
        if (first != null) return compare(ground, visible, traps, construction, true);
        if (construction == null) return new Route.Options(mob, List.of(), Map.of(), visible);
        // Compare a bridge with walking to the opposite bank, including a way down and back up.
        var last = construction.construction().getLast().offset(0, 1, 0);
        return new Approach(mob, core, start, last, speed).compare(ground, visible, traps, construction, false);
    }

    private Route.Options compare(Ground ground, Predicate<Cell> visible, Traps traps, Route construction, boolean wall) {
        var alternatives = new ArrayList<Route>();
        int rows = wall ? 1 : construction.construction().size();
        var passages = new LinkedHashMap<Cell, Route>();
        var estimate = traps.from(start);
        if (wall) {
            var direct = ground.barriers(start, first);
            if (direct.isEmpty()) return new Route.Options(mob, List.of(), Map.of(), visible);
            alternatives.add(new Route(List.of(), direct, distance(start, core) / speed));
        }
        if (construction != null) alternatives.add(construction);
        if (core.x() == start.x() && core.z() == start.z()) return new Route.Options(mob, alternatives, Map.of(), visible);
        var pending = new PriorityQueue<>(Comparator.comparingDouble(Step::walked)
                .thenComparingInt(s -> s.position.cell.x()).thenComparingInt(s -> s.position.cell.z())
                .thenComparingInt(s -> s.position.cell.y()));
        var reached = new HashMap<Position, List<Step>>();
        var neighbors = new HashMap<Cell, List<Cell>>();
        pending.add(new Step(new Position(start, List.of(), false), 0, null));
        while (!pending.isEmpty()) {
            var step = pending.remove();
            var here = step.position.cell;
            var earlier = reached.computeIfAbsent(step.position, ignored -> new ArrayList<>());
            if (earlier.stream().anyMatch(path -> path.covers(step))) continue;
            earlier.add(step);
            // A side gate can be at the near edge of a wide ditch. Walks still have to reach the far bank.
            int remaining = toBarrier(here);
            if (earlier.size() == 1 && remaining > 0 && remaining <= rows) {
                boolean direct = alongX() ? here.z() == first.z() : here.x() == first.x();
                // There is no gate directly in front of the builder at the brink, but one can
                // block the same column after descending into the ditch.
                if (wall ? !direct : !here.equals(start)) {
                    var ahead = alongX() ? here.offset(Integer.signum(first.x() - here.x()), 0, 0)
                            : here.offset(0, 0, Integer.signum(first.z() - here.z()));
                    var blocks = ground.barriers(here, ahead).stream().filter(part -> !part.isPartOfCore(core)).toList();
                    if (!blocks.isEmpty()) {
                        double walking = step.walked + 1 + distance(ahead, core);
                        alternatives.add(new Route(step.path(), blocks, walking / speed));
                    }
                }
            }
            for (var next : neighbors.computeIfAbsent(here, ground::steps)) {
                if (step.visited(next)) continue;
                double walked = step.walked + distance(here, next);
                // Continue along the row until a step through it is actually possible.
                if (toBarrier(next) < 0) {
                    // A door can occupy the starting cell. A step beyond it cannot itself be an entrance.
                    if (step.position.passage.isEmpty()) continue;
                    double seconds = (walked + distance(next, core)) / speed;
                    var through = new Route(step.pathTo(next), List.of(), seconds);
                    // A scout can see the entrance without seeing around the corner.
                    for (var part : step.position.passage) {
                        passages.merge(part, through, (a, b) -> estimate.applyAsDouble(a) <= estimate.applyAsDouble(b) ? a : b);
                    }
                    continue;
                }
                if (walked > Assault.DETECTION_RADIUS) continue;
                var position = step.position.advance(next, toBarrier(next) == 0, traps);
                pending.add(new Step(position, walked, step));
            }
        }
        return new Route.Options(mob, alternatives, passages, visible, estimate);
    }

    public boolean alongX() {
        // A wide body can touch an obstacle off to one side while advancing toward the core.
        int dx = core.x() - start.x();
        int dz = core.z() - start.z();
        if (first == null || Math.abs(dx) != Math.abs(dz)) return Math.abs(dx) > Math.abs(dz);
        return (first.x() - start.x()) * Integer.signum(dx) > (first.z() - start.z()) * Integer.signum(dz);
    }

    private int toBarrier(Cell from) {
        if (alongX()) return (first.x() - from.x()) * Integer.signum(core.x() - start.x());
        return (first.z() - from.z()) * Integer.signum(core.z() - start.z());
    }

    static double distance(Cell from, Cell to) {
        return Math.hypot(Math.hypot(from.x() - to.x(), from.z() - to.z()), from.y() - to.y());
    }

    // Two approaches can merge after different entrances or after just one crosses a visible trap.
    private record Position(Cell cell, List<Cell> passage, boolean exposed) {
        Position advance(Cell next, boolean onRow, Traps traps) {
            boolean danger = exposed || traps.crosses(cell, next);
            if (!onRow) return new Position(next, List.of(), danger);
            var crossing = new ArrayList<>(passage);
            crossing.add(next);
            return new Position(next, crossing, danger);
        }
    }

    private record Step(Position position, double walked, Step previous) {
        // A shorter approach can only replace another if it leaves at least the same
        // cells available for a crossing without retracing a previous visit to the row.
        boolean covers(Step other) {
            for (var step = previous; step != null; step = step.previous) {
                if (!step.position.passage.isEmpty() && !other.visited(step.position.cell)) return false;
            }
            return true;
        }

        boolean visited(Cell next) {
            for (var step = this; step != null; step = step.previous) {
                if (step.position.cell.equals(next)) return true;
            }
            return false;
        }

        List<Cell> pathTo(Cell exit) {
            var path = path();
            path.add(exit);
            return path;
        }

        List<Cell> path() {
            var path = new ArrayList<Cell>();
            for (var step = this; step.previous != null; step = step.previous) path.add(step.position.cell);
            return path.reversed();
        }
    }
}
