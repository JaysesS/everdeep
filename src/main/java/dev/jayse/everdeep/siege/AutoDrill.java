package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

public final class AutoDrill {
    // First model: a stack covers 15 minutes on stone even at legendary speed.
    public static final int BLOCKS_PER_COAL = 64;
    private static final BigDecimal STONE_HARDNESS = BigDecimal.valueOf(1.5);

    public record State(GearRarity rarity, long fuel, int depth, int progress, int next, int duration,
                        Set<Integer> stopped) {
        public State { stopped = Set.copyOf(stopped); }

        public static State fresh(GearRarity rarity, long fuel) {
            return new State(rarity, fuel, 0, 0, 0, 0, Set.of());
        }

        public int side() { return 3 + 2 * rarity.ordinal(); }

        public int seconds() {
            return switch (rarity) {
                case COMMON -> 60;
                case UNCOMMON -> 50;
                case RARE -> 45;
                case EPIC -> 40;
                case LEGENDARY -> 30;
            };
        }
    }

    public record Dismantled(GearRarity rarity, long fuel) {
        public long coal() { return fuel / BLOCKS_PER_COAL; }
        public int remainder() { return (int) (fuel % BLOCKS_PER_COAL); }

        public void returnCoal(IntConsumer giveStack) {
            for (long left = coal(); left > 0; left -= 64) giveStack.accept((int) Math.min(left, 64));
        }
    }

    public sealed interface Target {}
    public enum Presence { INSTALLED, MISSING, UNLOADED }
    public enum Surface implements Target { AIR, BARRIER, UNLOADED }
    public record Rock(float hardness, HandDrill.Level required, boolean reclaimed) implements Target {
        public Rock(float hardness, HandDrill.Level required) { this(hardness, required, false); }
    }

    record Delivery(int count, boolean mined) {
        Delivery combine(Delivery other) {
            return new Delivery(count + other.count, mined || other.mined);
        }
    }

    public interface Ground {
        default Presence presence(Cell machine) { return Presence.INSTALLED; }

        default boolean loaded(Cell first, Cell last) {
            for (int x = first.x(); x <= last.x(); x++) {
                for (int z = first.z(); z <= last.z(); z++) {
                    if (target(new Cell(x, first.y(), z)) == Surface.UNLOADED) return false;
                }
            }
            return true;
        }

        Target target(Cell part);
        Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool);
    }

    private final GearRarity rarity;
    private final Predicate<Cell> protectedCell;
    private final HandDrill.Level level;
    private final int side;
    private final int stoneTicks;
    private final Set<Integer> stopped;
    private int duration;
    private long fuel;
    private int depth;
    private int progress;
    private int next;
    private boolean running;
    private boolean missing;

    AutoDrill(State state, Predicate<Cell> protectedCell) {
        this.protectedCell = protectedCell;
        rarity = state.rarity;
        level = HandDrill.Level.forRarity(rarity);
        side = state.side();
        stoneTicks = state.seconds() * 20;
        stopped = new HashSet<>(state.stopped);
        duration = state.duration;
        fuel = state.fuel;
        depth = state.depth;
        progress = state.progress;
        next = state.next;
    }

    public State state() { return new State(rarity, fuel, depth, progress, next, duration, stopped); }

    boolean running() { return running; }

    Dismantled pack() { return new Dismantled(rarity, fuel); }

    AutoDrill relocated() { return new AutoDrill(State.fresh(rarity, fuel), protectedCell); }

    int radius() { return side / 2; }

    int fuel(int coal) {
        if (coal <= 0 || running) return 0;
        int accepted = (int) Math.min(coal, (Long.MAX_VALUE - fuel) / BLOCKS_PER_COAL);
        fuel += (long) accepted * BLOCKS_PER_COAL;
        return accepted;
    }

    boolean advance(Cell machine, Ground ground, BiConsumer<String, Delivery> deliver) {
        if (fuel <= 0 || running || stopped.size() == side * side) return false;
        running = true;
        try {
            var presence = ground.presence(machine);
            if (presence != Presence.UNLOADED) missing = presence == Presence.MISSING;
            if (missing) return false;
            // Request the whole layer even if the machine's chunk has yet to load.
            boolean ready = ground.loaded(cell(machine, 0), cell(machine, side * side - 1));
            if (!ready || presence == Presence.UNLOADED) return false;
            int blocked = stopped.size();
            return advanceLayer(machine, ground, deliver) || stopped.size() != blocked;
        } finally {
            running = false;
        }
    }

    private boolean advanceLayer(Cell machine, Ground ground, BiConsumer<String, Delivery> deliver) {
        if (duration == 0) duration = measure(machine, ground);
        if (duration == 0) return false;
        boolean waiting = progress < duration;
        if (waiting) progress++;
        if (progress < duration) return true;
        int required = measure(machine, ground);
        if (required == 0) return waiting;
        if (required > duration) {
            duration = required;
            return true;
        }
        return mineLayer(machine, ground, deliver) || waiting;
    }

    private Cell cell(Cell machine, int column) {
        return machine.offset(column % side - side / 2, -depth - 1, column / side - side / 2);
    }

    private Target target(Cell pos, Ground ground) {
        if (protectedCell.test(pos)) return Surface.BARRIER;
        var target = ground.target(pos);
        if (target instanceof Rock rock && (rock.hardness < 0 || rock.required.ordinal() > level.ordinal())) {
            return Surface.BARRIER;
        }
        return target;
    }

    private int ticks(float hardness) {
        if (hardness == 1.5f) return stoneTicks;
        // Widening 0.3f to double would charge an extra tick for glass.
        var time = new BigDecimal(Float.toString(hardness)).multiply(BigDecimal.valueOf(stoneTicks))
                .divide(STONE_HARDNESS, 0, RoundingMode.CEILING);
        return Math.max(1, time.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue());
    }

    private int measure(Cell machine, Ground ground) {
        float hardest = 0;
        for (int i = next; i < side * side; i++) {
            if (stopped.contains(i)) continue;
            var target = target(cell(machine, i), ground);
            if (target == Surface.UNLOADED) return 0;
            if (target == Surface.BARRIER) stopped.add(i);
            if (target instanceof Rock rock) hardest = Math.max(hardest, rock.hardness);
        }
        return ticks(hardest);
    }

    private boolean mineLayer(Cell machine, Ground ground, BiConsumer<String, Delivery> deliver) {
        int start = next;
        var items = new HashMap<String, Delivery>();
        for (; next < side * side; next++) {
            if (stopped.contains(next)) continue;
            var cell = cell(machine, next);
            var target = target(cell, ground);
            if (target == Surface.UNLOADED) break;
            if (target == Surface.BARRIER) stopped.add(next);
            if (!(target instanceof Rock rock)) continue;
            if (fuel == 0 || ticks(rock.hardness) > progress) break;
            var drops = ground.mine(cell, level);
            if (drops.isEmpty()) break;
            drops.get().forEach((id, count) ->
                    items.merge(id, new Delivery(count, !rock.reclaimed && count > 0), Delivery::combine));
            fuel--;
        }
        boolean advanced = next != start;
        if (next == side * side) {
            if (stopped.size() < side * side) depth++;
            next = 0;
            progress = 0;
            duration = 0;
        }
        items.forEach(deliver);
        return advanced;
    }
}
