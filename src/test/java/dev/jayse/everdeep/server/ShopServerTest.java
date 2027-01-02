package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Shop.Result.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.study;
import static dev.jayse.everdeep.siege.Research.Technology.*;
import static org.junit.jupiter.api.Assertions.*;

class ShopServerTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell corner = new Cell(1, 70, 1);
    private final UUID token = new UUID(2, 1);
    private final List<Participant.Notice> updates = new ArrayList<>();
    private final List<Participant.Notice> buyers = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, buyers::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, updates::add);
    private final List<Participant> team = List.of(one, two);
    private final List<Shop.Lot> given = new ArrayList<>();
    private final Shop.Inventory inventory = roomFor(16);

    private SiegeData open() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(12, Set.of(), Map.of());
        var view = new Siege.View(core, 1000, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var data = new SiegeData(new Siege(ZOMBIES, view));
        data.siege().offerRepair(one, corner, token).orElseThrow();
        return data;
    }

    @Test
    void firstModelChecksTheClickedPartAndSavesOnlyTheCompletePurchase() {
        var data = open();
        var watching = data.siege().offerRepair(two, core, two.id()).orElseThrow();
        var full = new Buy(token, 0, "minecraft:cobblestone");
        var buy = new Buy(token, 1, "minecraft:arrow");
        assertEquals(new Receipt(token, 0, NO_SPACE, 12),
                CoreRepairs.buy(data, one.id(), full, corner::equals, inventory, team));
        assertTrue(given.isEmpty());
        assertFalse(data.isDirty());
        assertEquals(new Receipt(token, 1, BOUGHT, 4),
                CoreRepairs.buy(data, one.id(), buy, corner::equals, inventory, team));
        assertTrue(data.isDirty());
        assertEquals(4, Menu.refresh(watching, updates.getLast().view()).coins());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(4, restored.siege().view().orElseThrow().assets().coins());
        assertEquals(12, restored.siege().view().orElseThrow().assets().earned());
        assertEquals(new Receipt(token, 1, CLOSED, 4),
                CoreRepairs.buy(restored, one.id(), buy, ignored -> fail(), inventory, team));
        assertEquals(List.of(new Shop.Lot("minecraft:arrow", 16, 8)), given);
    }

    @Test
    void firstModelBothOpenMenusReceiveTheNewLotsBeforeEitherPlayerBuys() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(42, Set.of("minecraft:iron_ingot", "minecraft:crossbow"), Map.of());
        var view = new Siege.View(core, 1000, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view, 2, new Siege.History(1, 0, 0, 0, Set.of(), 3), Set.of());
        var data = new SiegeData(siege);
        siege.offerRepair(one, corner, token).orElseThrow();
        siege.offerRepair(two, core, two.id()).orElseThrow();
        var original = Shop.catalog(view);
        checkLots(data, 4, 16, original, 42);
        study(siege, team, RESERVES);
        checkLots(data, 5, 16, original, 28);
        study(siege, team, SUPPLY);
        checkLots(data, 5, 20, original, 14);
        assertEquals(6, given.size());
    }

    private void checkLots(SiegeData data, int bread, int arrows, List<Shop.Lot> original, long balance) {
        var siege = data.siege();
        var view = siege.view().orElseThrow();
        if (bread != 4) {
            assertEquals(Participant.Event.UPDATE, buyers.getLast().event());
            assertEquals(view, buyers.getLast().view());
            assertEquals(buyers.getLast(), updates.getLast());
        }
        var food = new Shop.Lot("minecraft:bread", bread, 6);
        var ammo = new Shop.Lot("minecraft:arrow", arrows, 8);
        var expected = new ArrayList<>(original);
        expected.set(2, food);
        expected.set(3, ammo);
        for (var player : team) {
            var offer = siege.repairOffer(player.id()).orElseThrow();
            var menu = Menu.refresh(offer, view);
            assertEquals(expected, menu.terms().goods());
            assertEquals(balance, menu.coins());
        }
        purchase(data, one, food, 4, balance);
        purchase(data, two, ammo, 16, balance - food.price());
    }

    private void purchase(SiegeData data, Participant buyer, Shop.Lot lot, int oldSize, long balance) {
        var siege = data.siege();
        var offer = siege.repairOffer(buyer.id()).orElseThrow();
        long number = offer.nextPurchase();
        if (lot.count() > oldSize) {
            int received = given.size();
            var tooSmall = new Buy(offer.token(), number++, lot.item());
            var refusal = CoreRepairs.buy(data, buyer.id(), tooSmall, p -> true, roomFor(oldSize), team);
            assertEquals(NO_SPACE, refusal.result());
            assertEquals(balance, refusal.coins());
            assertEquals(received, given.size());
        }
        var request = new Buy(offer.token(), number, lot.item());
        var receipt = CoreRepairs.buy(data, buyer.id(), request, p -> true, roomFor(lot.count()), team);
        assertEquals(BOUGHT, receipt.result());
        assertEquals(lot, given.getLast());
        long left = balance - lot.price();
        assertEquals(left, receipt.coins());
        assertEquals(left, Menu.refresh(siege.repairOffer(one.id()).orElseThrow(), buyers.getLast().view()).coins());
        assertEquals(left, Menu.refresh(siege.repairOffer(two.id()).orElseThrow(), updates.getLast().view()).coins());
    }

    private Shop.Inventory roomFor(int capacity) {
        return new Shop.Inventory() {
            public boolean fits(Shop.Order order) { return order.lot().count() <= capacity; }
            public void give(Shop.Order order) { given.add(order.lot()); }
        };
    }

    @Test
    void losingReachOrChangingDimensionVoidsTheMenuWithoutSpending() {
        var data = open();
        var buy = new Buy(token, 0, "minecraft:arrow");
        assertEquals(new Receipt(token, 0, NO_ACCESS, 12),
                CoreRepairs.buy(data, one.id(), buy, part -> false, inventory, team));
        assertTrue(data.siege().repairOffer(one.id()).isEmpty());
        assertTrue(given.isEmpty());
        assertFalse(data.isDirty());
    }
}
