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
    private final Terms terms = new Terms(100, List.of(stone, bread));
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
}
