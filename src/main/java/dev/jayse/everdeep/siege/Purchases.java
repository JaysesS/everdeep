package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.Shop.Inventory;
import dev.jayse.everdeep.siege.Shop.Lot;
import dev.jayse.everdeep.siege.Shop.Order;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToLongFunction;

final class Purchases {
    private final Map<UUID, Map<Lot, Order>> paid = new HashMap<>();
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

    int recover(UUID player, ToLongFunction<Order> received, Inventory inventory) {
        var orders = paid.get(player);
        if (orders == null || delivering(player)) return 0;
        int delivered = 0;
        for (var order : orders.values()) {
            long done = received.applyAsLong(order);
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
