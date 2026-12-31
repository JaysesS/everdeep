package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class Expeditions {
    public enum Result { ENTERED, RETURNED, CLOSED, BLOCKED, LOADING }

    public interface Connection {
        Siege.Dimension dimension();
        boolean dead();
        boolean removed();
        void bind(Siege.Dimension dimension);
    }

    public interface Travel {
        Cell preparePlatform();
        MiningPortals.Site portals();
        ReturnPoint.Surface surfaceExit(Cell entrance);
        ReturnPoint.Landing inspect(ReturnPoint point);
        boolean move(ReturnPoint target);
    }

    private final Map<UUID, Cell> entrances = new HashMap<>();
    private final long generation;
    private long next;
    private Cell exit;
    private Cell plannedExit;
    final DrillRelocation drills;

    public Expeditions(Cell exit, Map<UUID, Cell> entrances) {
        this(0, 0, exit, entrances);
    }

    public Expeditions(long generation, long next, Cell exit, Map<UUID, Cell> entrances) {
        this(generation, next, exit, entrances, null);
    }

    public Expeditions(long generation, long next, Cell exit, Map<UUID, Cell> entrances, Cell plannedExit) {
        this(generation, next, exit, entrances, plannedExit, false);
    }

    public Expeditions(long generation, long next, Cell exit, Map<UUID, Cell> entrances, Cell plannedExit,
                       boolean drillsPlanned) {
        this.generation = generation;
        this.next = next;
        this.plannedExit = changing() ? plannedExit : null;
        this.drills = new DrillRelocation(changing() && drillsPlanned);
        this.exit = exit;
        this.entrances.putAll(entrances);
    }

    public long generation() { return generation; }
    public long next() { return next; }
    public boolean changing() { return next != generation; }
    public Cell plannedExit() { return plannedExit; }
    public boolean drillsPlanned() { return drills.planned(); }

    public Cell planPlatform(Supplier<Cell> choose, Runnable checkpoint) {
        if (!changing()) return null;
        if (plannedExit == null) {
            plannedExit = choose.get();
            if (plannedExit != null) checkpoint.run();
        }
        return plannedExit;
    }

    void closeAfter(long battle) {
        if (battle > generation && !changing()) next = battle;
    }

    void restoreEntrance(UUID id, Cell gate) {
        entrances.put(id, gate);
    }

    void forgetEntrance(UUID id) {
        // A return can finish before the server observes the mine's occupants for this tick.
        drills.interrupted();
        entrances.remove(id);
    }

    public Cell exit() {
        return exit;
    }

    public Map<UUID, Cell> entrances() {
        return Map.copyOf(entrances);
    }

    Result use(UUID id, Siege.Dimension source, Cell gate, Travel travel, BooleanSupplier open) {
        if (!open.getAsBoolean()) return Result.CLOSED;
        boolean entering = source == Siege.Dimension.OVERWORLD;
        if (entering) {
            if (exit == null) exit = travel.preparePlatform();
            if (!open.getAsBoolean()) return Result.CLOSED;
            if (exit == null || !MiningPortals.repair(exit, travel.portals())) return Result.BLOCKED;
        } else if (source != Siege.Dimension.MINING || !gate.equals(exit) || !entrances.containsKey(id)) {
            return Result.CLOSED;
        }
        var origin = entering ? exit : entrances.get(id);
        var destination = entering ? Siege.Dimension.MINING : Siege.Dimension.OVERWORLD;
        var target = ReturnPoint.near(destination, origin,
                p -> (!entering || MiningPortals.clear(origin, p.feet())) && travel.inspect(p).possible());
        if (target == null && !entering && open.getAsBoolean()) {
            var surface = travel.surfaceExit(origin);
            if (surface.loading()) return Result.LOADING;
            target = surface.point();
        }
        if (!open.getAsBoolean()) return Result.CLOSED;
        if (target == null || target.dimension() != destination) return Result.BLOCKED;
        var landing = travel.inspect(target);
        if (!open.getAsBoolean()) return Result.CLOSED;
        if (!landing.possible()) return Result.BLOCKED;
        if (!landing.loaded()) return Result.LOADING;
        if (!travel.move(target)) return Result.BLOCKED;
        if (entering) entrances.put(id, gate);
        else forgetEntrance(id);
        return entering ? Result.ENTERED : Result.RETURNED;
    }
}
