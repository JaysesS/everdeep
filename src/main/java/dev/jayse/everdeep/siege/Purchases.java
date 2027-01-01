package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.CoreRepair.Expense;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.Shop.Inventory;
import dev.jayse.everdeep.siege.Shop.Lot;
import dev.jayse.everdeep.siege.Shop.Order;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

final class Purchases {
    private final Map<UUID, Map<Lot, Order>> paid = new HashMap<>();
    private final Map<UUID, Map<Payment, List<Expense>>> repairs = new HashMap<>();
    private final Set<UUID> delivering = new HashSet<>();

    Order next(UUID player, int siege, long battle, Lot lot) {
        var last = paid.getOrDefault(player, Map.of()).get(lot);
        return new Order(player, siege, battle, lot, last == null ? 1 : last.paid() + 1);
    }

    List<Order> orders() {
        return paid.values().stream().flatMap(orders -> orders.values().stream()).toList();
    }

    void record(Order order) {
        paid.computeIfAbsent(order.player(), id -> new LinkedHashMap<>()).put(order.lot(), order);
    }

    void clear() {
        paid.clear();
        repairs.clear();
    }

    boolean delivering(UUID player) {
        return delivering.contains(player);
    }

    void give(Order order, Inventory inventory) {
        delivering.add(order.player());
        try {
            inventory.give(order);
        } finally {
            delivering.remove(order.player());
        }
    }

    Expense expense(UUID player, Payment payment) {
        var history = repairs.getOrDefault(player, Map.of()).get(payment);
        return history == null ? null : history.getLast();
    }

    List<Expense> expenses() {
        return repairs.values().stream().flatMap(costs -> costs.values().stream()).flatMap(List::stream).toList();
    }

    private Order material(UUID player, Payment payment) {
        for (var order : paid.getOrDefault(player, Map.of()).values()) {
            if (order.lot().count() == 1 && order.lot().item().equals(payment.item())) return order;
        }
        return null;
    }

    void spend(UUID player, int siege, Payment payment, CoreRepair.Materials inventory) {
        var previous = expense(player, payment);
        long spent = previous == null ? 0 : previous.spent();
        var order = material(player, payment);
        long received = order == null ? 0 : inventory.received(order);
        record(new Expense(player, siege, payment, spent + 1, received, OptionalLong.empty()));
    }

    void record(Expense expense) {
        var history = repairs.computeIfAbsent(expense.player(), id -> new EnumMap<>(Payment.class))
                .computeIfAbsent(expense.payment(), payment -> new ArrayList<>());
        // Only a delivery between repairs changes which purchases can cover the next payment.
        if (!history.isEmpty() && history.getLast().received() == expense.received()
                && history.getLast().shopLimit().isEmpty()) history.removeLast();
        history.add(expense);
    }

    void settle(UUID player, Shop.Receipts inventory) {
        if (delivering(player)) return;
        for (var history : repairs.getOrDefault(player, Map.of()).values()) {
            if (inventory.spent(history.getLast()) >= history.getLast().spent()) continue;
            for (var expense : history) settle(expense, inventory);
        }
    }

    private void settle(Expense expense, Shop.Receipts inventory) {
        long missing = expense.spent() - inventory.spent(expense);
        if (missing <= 0) return;
        // A single ingot bought and spent between player saves cancels out before checking free slots.
        var order = material(expense.player(), expense.payment());
        if (order != null) {
            long received = inventory.received(order);
            long offset = Math.min(missing, expense.received() - received);
            // Earlier saves recorded a single upper bound instead of the payment history.
            if (expense.shopLimit().isPresent()) {
                offset = Math.min(offset, expense.shopLimit().getAsLong() - inventory.spentFromShop(expense));
            }
            if (offset > 0) {
                inventory.confirm(new Order(order.player(), order.siege(), order.battle(), order.lot(), received + offset));
                missing -= offset;
            }
        }
        // Only reconcile the old inventory. Never charge for a missing item on a later visit.
        while (missing > 0 && inventory.consume(expense.payment())) missing--;
        inventory.confirm(expense);
    }

    int recover(UUID player, Shop.Receipts inventory) {
        if (delivering(player)) return 0;
        var orders = paid.get(player);
        if (orders == null) return 0;
        int delivered = 0;
        for (var order : orders.values()) {
            long done = inventory.received(order);
            while (done < order.paid()) {
                var next = order.after(done);
                if (!inventory.fits(next)) break;
                give(next, inventory);
                done++;
                delivered++;
            }
        }
        return delivered;
    }
}
