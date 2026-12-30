package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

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

    public Expeditions(Cell exit, Map<UUID, Cell> entrances) {
        this(0, 0, exit, entrances);
    }

    public Expeditions(long generation, long next, Cell exit, Map<UUID, Cell> entrances) {
        this.generation = generation;
        this.next = next;
        this.exit = exit;
        this.entrances.putAll(entrances);
    }

    public long generation() { return generation; }
    public long next() { return next; }
    public boolean changing() { return next != generation; }

    void closeAfter(long battle) {
        if (battle > generation && !changing()) next = battle;
    }

    void forgetEntrance(UUID id) {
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
        else entrances.remove(id);
        return entering ? Result.ENTERED : Result.RETURNED;
    }
}
