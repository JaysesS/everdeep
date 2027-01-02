package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.network.RepairPackets.Terms;
import dev.jayse.everdeep.siege.Shop;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Shop.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class ShopOrdersTest {
    private final UUID token = new UUID(2, 1);
    private final Shop.Lot stone = new Shop.Lot("minecraft:cobblestone", 64, 10);
    private final Shop.Lot bread = new Shop.Lot("minecraft:bread", 4, 6);
    private final Terms terms = new Terms(100, 10, List.of(stone, bread));
    private final ShopOrders orders = new ShopOrders(new Menu(token, 900, 1000, 24, terms, Mode.OPEN));
    private final List<Receipt> messages = new ArrayList<>();

    @Test
    void partnerSpendingChangesTheBalanceButDoesNotEraseMyRefusal() {
        var request = orders.buy(stone);
        var full = new Receipt(token, request.number(), NO_SPACE, 24);
        orders.receive(full, messages::add);
        assertEquals(full, orders.latest());
        orders.update(new Menu(token, 900, 1000, 16, terms, Mode.UPDATE));
        assertEquals(16, orders.menu().coins());
        assertEquals(full, orders.latest());
    }

    @Test
    void aQuickSecondOrderKeepsTheReasonForTheFirstRefusal() {
        var first = orders.buy(stone);
        var second = orders.buy(bread);
        var full = new Receipt(token, first.number(), NO_SPACE, 24);
        var success = new Receipt(token, second.number(), BOUGHT, 18);
        orders.receive(full, messages::add);
        orders.update(new Menu(token, 900, 1000, 18, terms, Mode.UPDATE));
        orders.receive(success, messages::add);
        assertEquals(success, orders.latest());
        assertEquals(List.of(full), messages);
    }

    @Test
    void aLateSuccessDoesNotReplaceTheLatestFailure() {
        var first = orders.buy(bread);
        var second = orders.buy(stone);
        var success = new Receipt(token, first.number(), BOUGHT, 18);
        var full = new Receipt(token, second.number(), NO_SPACE, 18);
        orders.receive(full, messages::add);
        orders.receive(success, messages::add);
        assertEquals(full, orders.latest());
        assertEquals(List.of(full, success), messages);
    }

    @Test
    void openingProductsAddsASecondPageWithoutReopeningTheWindowOrResettingTheOrderNumber() {
        var supplies = List.of(stone, bread, new Shop.Lot("minecraft:arrow", 2, 1),
                new Shop.Lot("minecraft:oak_log", 3, 5));
        var goods = new ArrayList<>(supplies);
        var parts = List.of(new Shop.Lot("minecraft:crossbow", 1, 5), new Shop.Lot("minecraft:redstone", 1, 3),
                new Shop.Lot("minecraft:copper_ingot", 1, 1), new Shop.Lot("minecraft:iron_ingot", 1, 2));
        orders.update(menu(goods));
        assertEquals(1, orders.pageCount());
        assertEquals(supplies, orders.visible());
        var first = orders.buy(stone);
        goods.add(parts.getFirst());
        assertTrue(orders.update(menu(goods)));
        assertEquals(2, orders.pageCount());
        assertEquals(supplies, orders.visible());
        orders.turn(1);
        assertEquals(List.of(parts.getFirst()), orders.visible());
        goods.addAll(parts.subList(1, 4));
        assertTrue(orders.update(menu(goods)));
        assertEquals(parts, orders.visible());
        var next = orders.buy(orders.visible().getLast());
        assertEquals(parts.getLast().item(), next.item());
        assertEquals(first.token(), next.token());
        assertEquals(first.number() + 1, next.number());
        orders.turn(-1);
        assertEquals(supplies, orders.visible());
        orders.turn(1);
        orders.update(menu(supplies));
        assertEquals(supplies, orders.visible());
    }

    private Menu menu(List<Shop.Lot> goods) {
        return new Menu(token, 900, 1000, 24, new Terms(100, 10, List.copyOf(goods)), Mode.UPDATE);
    }
}
