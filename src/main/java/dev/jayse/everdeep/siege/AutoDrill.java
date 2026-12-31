package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

public final class AutoDrill {
    // First model: a stack covers 15 minutes on stone even at legendary speed.
    public static final int BLOCKS_PER_COAL = 64;

    public record State(GearRarity rarity, long fuel, int depth, int progress, int next) {
        public static State empty(GearRarity rarity) { return new State(rarity, 0, 0, 0, 0); }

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

    public interface Ground {
        boolean stone(Cell part);
        Map<String, Integer> mine(Cell part);
    }

    private final GearRarity rarity;
    private long fuel;
    private int depth;
    private int progress;
    private int next;
    private boolean running;

    AutoDrill(State state) {
        rarity = state.rarity;
        fuel = state.fuel;
        depth = state.depth;
        progress = state.progress;
        next = state.next;
    }

    public State state() { return new State(rarity, fuel, depth, progress, next); }

    int fuel(int coal) {
        if (coal <= 0 || running) return 0;
        int accepted = (int) Math.min(coal, (Long.MAX_VALUE - fuel) / BLOCKS_PER_COAL);
        fuel += (long) accepted * BLOCKS_PER_COAL;
        return accepted;
    }

    boolean advance(Cell machine, Ground ground, BiConsumer<String, Integer> deliver) {
        if (fuel <= 0 || running) return false;
        int ticks = state().seconds() * 20;
        if (progress < ticks) progress++;
        if (progress < ticks) return true;
        running = true;
        try {
            int side = state().side();
            var items = new HashMap<String, Integer>();
            while (next < side * side && fuel > 0) {
                var cell = machine.offset(next % side - side / 2, -depth - 1, next / side - side / 2);
                if (!ground.stone(cell)) break;
                var drops = ground.mine(cell);
                if (drops.isEmpty()) break;
                drops.forEach((id, count) -> items.merge(id, count, Integer::sum));
                fuel--;
                next++;
            }
            if (next == side * side) {
                depth++;
                next = 0;
                progress = 0;
            }
            items.forEach(deliver);
            return true;
        } finally {
            running = false;
        }
    }
}
