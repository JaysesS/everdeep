package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;

public final class Shop {
    public record Lot(String item, int count, int price) {}

    public interface Inventory {
        // Probe the same main inventory without changing it. Give runs immediately after a successful probe.
        boolean fits(Lot lot);
        void give(Lot lot);
    }

    public enum Result {
        BOUGHT, CLOSED, NO_ACCESS, UNAVAILABLE, INSUFFICIENT, NO_SPACE, REPEATED, OUT_OF_ORDER;

        public boolean closesMenu() {
            return this == CLOSED || this == NO_ACCESS;
        }
    }

    private static final List<Lot> SUPPLIES = List.of(
            new Lot("minecraft:cobblestone", 64, 10),
            new Lot("minecraft:oak_log", 8, 12),
            new Lot("minecraft:bread", 4, 6),
            new Lot("minecraft:arrow", 16, 8));

    private static final List<Lot> ADDITIONAL = List.of(
            new Lot("minecraft:iron_ingot", 1, 10),
            new Lot("minecraft:copper_ingot", 1, 6),
            new Lot("minecraft:redstone", 4, 8),
            new Lot("minecraft:crossbow", 1, 30));

    public static boolean additional(String item) {
        return ADDITIONAL.stream().anyMatch(lot -> lot.item().equals(item));
    }

    public static List<Lot> catalog(Siege.View view) {
        if (view.stage() != Siege.Stage.PREPARATION || view.ticksLeft() <= 0) return List.of();
        var unlocked = view.assets().shop();
        if (unlocked.isEmpty()) return SUPPLIES;
        var goods = new ArrayList<>(SUPPLIES);
        for (var lot : ADDITIONAL) if (unlocked.contains(lot.item())) goods.add(lot);
        return List.copyOf(goods);
    }
}
