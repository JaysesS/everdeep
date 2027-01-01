package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Shop.Result.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ShopTest {
    private static final String STONE = "minecraft:cobblestone";
    private static final String ARROW = "minecraft:arrow";
    private static final String LOG = "minecraft:oak_log";
    private static final String BREAD = "minecraft:bread";
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);
    private final UUID token = new UUID(2, 1);
    private final Pack pack = new Pack();

    private static class Pack implements Shop.Inventory {
        private final List<Shop.Lot> received = new ArrayList<>();
        private int room = 256;

        @Override public boolean fits(Shop.Order order) { return order.lot().count() <= room; }

        @Override public void give(Shop.Order order) {
            assertTrue(fits(order));
            var lot = order.lot();
            room -= lot.count();
            received.add(lot);
        }
    }

    private Siege preparing(long coins) {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(coins, Set.of(), Map.of());
        var view = new Siege.View(core, 1000, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view);
        siege.offerRepair(one, core, token, false).orElseThrow();
        return siege;
    }

    private Shop.Lot lot(String item) {
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        return Shop.catalog(Siege.View.preparation(core, 1000, wave)).stream()
                .filter(lot -> lot.item().equals(item)).findFirst().orElseThrow();
    }

    @Test
    void firstModelThreeSeparateRequestsForTheSameLotSucceedButAReplayNeverDeliversTwice() {
        var siege = preparing(30);
        for (int request = 0; request < 3; request++) {
            assertEquals(BOUGHT, siege.buy(one.id(), token, request, STONE, pack, team));
            assertEquals(REPEATED, siege.buy(one.id(), token, request, STONE, pack, team));
            assertEquals(30 - (request + 1) * 10, left.getLast().view().assets().coins());
            assertEquals(request + 1, pack.received.size());
        }
        assertEquals(INSUFFICIENT, siege.buy(one.id(), token, 3, STONE, pack, team));
        assertEquals(0, siege.view().orElseThrow().assets().coins());
        assertEquals(3, pack.received.size());
        assertEquals(left, right);
    }

    @Test
    void noPartialDeliveryNoSellAndNoTransferOfARequestToAnotherPlayerOrAnotherWindow() {
        var logs = lot(LOG);
        var siege = preparing(2L * logs.price());
        var otherToken = new UUID(2, 2);
        siege.offerRepair(two, core, otherToken, false).orElseThrow();
        var otherPack = new Pack();
        assertEquals(CLOSED, siege.buy(two.id(), token, 0, LOG, otherPack, team));
        pack.room = logs.count() - 1;
        assertEquals(NO_SPACE, siege.buy(one.id(), token, 0, LOG, pack, team));
        pack.room = logs.count();
        assertEquals(REPEATED, siege.buy(one.id(), token, 0, LOG, pack, team));
        assertEquals(UNAVAILABLE, siege.buy(one.id(), token, 1, "sell", pack, team));
        assertEquals(UNAVAILABLE, siege.buy(one.id(), token, 2, "minecraft:iron_ingot", pack, team));
        assertEquals(2L * logs.price(), siege.view().orElseThrow().assets().coins());
        assertTrue(pack.received.isEmpty());
        assertEquals(BOUGHT, siege.buy(two.id(), otherToken, 0, LOG, otherPack, team));
        assertEquals(List.of(logs), otherPack.received);
        assertTrue(pack.received.isEmpty());
        siege.closeRepair(one.id());
        var next = new UUID(2, 3);
        siege.offerRepair(one, core, next, false).orElseThrow();
        assertEquals(CLOSED, siege.buy(one.id(), token, 3, LOG, pack, team));
        assertEquals(BOUGHT, siege.buy(one.id(), next, 0, LOG, pack, team));
        assertEquals(List.of(logs), pack.received);
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(left, right);
    }

    @Test
    void closedInBattleEvenWithANewRepairOfferOrTheOldSession() {
        var siege = preparing(24);
        assertTrue(siege.advance(40, team));
        assertEquals(CLOSED, siege.buy(one.id(), token, 0, STONE, pack, team));
        var battle = new UUID(2, 2);
        siege.offerRepair(one, core, battle, false).orElseThrow();
        assertEquals(CLOSED, siege.buy(one.id(), battle, 0, STONE, pack, team));
        assertTrue(Shop.catalog(siege.view().orElseThrow()).isEmpty());
        assertTrue(pack.received.isEmpty());
        assertEquals(24, siege.view().orElseThrow().assets().coins());
    }

    @Test
    void fullInventoryRefusesTheBatchButASecondNumberWorksAfterMakingRoom() {
        var bread = lot(BREAD);
        var siege = preparing(bread.price());
        pack.room = 0;
        assertEquals(NO_SPACE, siege.buy(one.id(), token, 0, BREAD, pack, team));
        assertTrue(pack.received.isEmpty());
        assertEquals(bread.price(), siege.view().orElseThrow().assets().coins());
        pack.room = bread.count();
        assertEquals(REPEATED, siege.buy(one.id(), token, 0, BREAD, pack, team));
        assertEquals(BOUGHT, siege.buy(one.id(), token, 1, BREAD, pack, team));
        assertEquals(List.of(bread), pack.received);
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(left, right);
    }

    @Test
    void givingTheLotCannotSpendTheSameCoinsAgain() {
        var siege = preparing(lot(STONE).price());
        var otherToken = new UUID(2, 2);
        siege.offerRepair(two, core, otherToken, false).orElseThrow();
        var otherPack = new Pack();
        Pack buyer = new Pack() {
            @Override public void give(Shop.Order order) {
                super.give(order);
                assertEquals(REPEATED, siege.buy(one.id(), token, 0, STONE, this, team));
                assertEquals(INSUFFICIENT, siege.buy(two.id(), otherToken, 0, STONE, otherPack, team));
            }
        };
        assertEquals(BOUGHT, siege.buy(one.id(), token, 0, STONE, buyer, team));
        assertEquals(1, buyer.received.size());
        assertTrue(otherPack.received.isEmpty());
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(left, right);
    }

    @Test
    void anOfferDoesNotSurvivePauseOrRestartAndOnlyAnEligiblePlayerCanSpend() {
        var siege = preparing(24);
        assertEquals(OUT_OF_ORDER, siege.buy(one.id(), token, 9, LOG, pack, team));
        for (var absent : List.of(
                new Participant(one.id(), Siege.Dimension.END, true, false, n -> fail()),
                new Participant(one.id(), Siege.Dimension.OVERWORLD, false, false, n -> fail()),
                new Participant(one.id(), Siege.Dimension.OVERWORLD, true, true, n -> fail()), two)) {
            assertEquals(CLOSED, siege.buy(one.id(), token, 0, LOG, pack, List.of(absent)));
        }
        var restored = new Siege(ZOMBIES, siege.view().orElseThrow());
        assertEquals(CLOSED, restored.buy(one.id(), token, 0, LOG, pack, team));
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertEquals(CLOSED, siege.buy(one.id(), token, 0, LOG, pack, team));
        assertTrue(siege.resume(one.id(), siege.battleId(), team));
        assertEquals(CLOSED, siege.buy(one.id(), token, 0, LOG, pack, team));
        assertTrue(pack.received.isEmpty());
        assertEquals(24, siege.view().orElseThrow().assets().coins());
    }

    @Test
    void firstModelBuysWholeBatchesAtTheCoreAndKeepsTheTeamBalance() {
        var siege = preparing(24);
        assertEquals(BOUGHT, siege.buy(one.id(), token, 0, STONE, pack, team));
        assertEquals(14, left.getLast().view().assets().coins());
        assertEquals(BOUGHT, siege.buy(one.id(), token, 1, ARROW, pack, team));
        assertEquals(new Shop.Lot(LOG, 8, 12), lot(LOG));
        assertEquals(INSUFFICIENT, siege.buy(one.id(), token, 2, LOG, pack, team));
        assertEquals(6, right.getLast().view().assets().coins());
        assertEquals(6, siege.view().orElseThrow().assets().coins());
        assertEquals(BOUGHT, siege.buy(one.id(), token, 3, BREAD, pack, team));
        assertEquals(List.of(new Shop.Lot(STONE, 64, 10), new Shop.Lot(ARROW, 16, 8),
                new Shop.Lot(BREAD, 4, 6)), pack.received);
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(24, right.getLast().view().assets().earned());
        assertEquals(left, right);
    }
}
