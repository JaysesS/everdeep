package dev.jayse.everdeep.siege;

import java.util.List;

public final class Shop {
    public record Lot(String item, int count, int price) {}

    public interface Inventory {
        // Probe the same main inventory without changing it. Give runs immediately after a successful probe.
        boolean fits(Lot lot);
        void give(Lot lot);
    }

    public enum Result { BOUGHT, CLOSED, UNAVAILABLE, INSUFFICIENT, NO_SPACE, REPEATED }

    private static final List<Lot> SUPPLIES = List.of(
            new Lot("minecraft:cobblestone", 64, 10),
            new Lot("minecraft:oak_log", 8, 12),
            new Lot("minecraft:bread", 4, 6),
            new Lot("minecraft:arrow", 16, 8));

    public static List<Lot> catalog(Siege.View view) {
        return view.stage() == Siege.Stage.PREPARATION && view.ticksLeft() > 0 ? SUPPLIES : List.of();
    }
}
