package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Shop {
    public record Lot(String item, int count, int price) {}

    // The total for this player and batch spans waves, including purchases since the last player save.
    public record Order(UUID player, int siege, long battle, Lot lot, long paid) {
        Order after(long received) {
            return new Order(player, siege, battle, lot, received + 1);
        }
    }

    public interface Inventory {
        // Probe the same main inventory without changing it. Give runs immediately after a successful probe.
        boolean fits(Order order);
        void give(Order order);
    }

    public interface Receipts extends Inventory, CoreRepair.Materials {
        long received(Order order);
        void confirm(Order order);
        long spent(CoreRepair.Expense expense);
        long spentFromShop(CoreRepair.Expense expense);
        void confirm(CoreRepair.Expense expense);
    }

    public enum Result {
        BOUGHT, CLOSED, NO_ACCESS, UNAVAILABLE, INSUFFICIENT, NO_SPACE, REPEATED, OUT_OF_ORDER;

        public boolean closesMenu() {
            return this == CLOSED || this == NO_ACCESS;
        }
    }

    private static List<Lot> supplies(Siege.View view) {
        int extraBread = view.learned().contains(Research.Technology.RESERVES) ? 1 : 0;
        int extraArrows = view.learned().contains(Research.Technology.SUPPLY) ? 4 : 0;
        return List.of(new Lot("minecraft:cobblestone", 64, 10),
                new Lot("minecraft:oak_log", 8, 12),
                new Lot("minecraft:bread", 4 + extraBread, 6),
                new Lot("minecraft:arrow", 16 + extraArrows, 8));
    }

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
        if (unlocked.isEmpty()) return supplies(view);
        var goods = new ArrayList<>(supplies(view));
        for (var lot : ADDITIONAL) if (unlocked.contains(lot.item())) goods.add(lot);
        return List.copyOf(goods);
    }
}
