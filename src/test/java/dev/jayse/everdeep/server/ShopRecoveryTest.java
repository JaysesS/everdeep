package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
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

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.study;
import static dev.jayse.everdeep.siege.Research.Technology.*;
import static org.junit.jupiter.api.Assertions.*;

class ShopRecoveryTest {
    private static final Shop.Lot STONE = new Shop.Lot("minecraft:cobblestone", 64, 10);
    private static final Shop.Lot BREAD = new Shop.Lot("minecraft:bread", 4, 6);
    private final Cell core = new Cell(0, 70, 0);
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(one, two);
    private final UUID token = new UUID(2, 1);
    private final List<Shop.Lot> items = new ArrayList<>();
    private int room = 256;
    private final ShopDelivery.Slots slots = new ShopDelivery.Slots() {
        public boolean consume(Payment payment) { return fail(); }
        public boolean fits(Shop.Lot lot) { return lot.count() <= room; }
        public void give(Shop.Lot lot) {
            assertTrue(fits(lot));
            items.add(lot);
            room -= lot.count();
        }
    };
    private final CompoundTag player = new CompoundTag();
    private SiegeData data = start();
    private CompoundTag world;

    private SiegeData start() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(36, Set.of(), Map.of());
        var view = new Siege.View(core, 400, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view);
        siege.offerRepair(one, core, token).orElseThrow();
        return new SiegeData(siege);
    }

    private void buy(int number, Shop.Lot lot) {
        int before = items.size();
        var delivery = new ShopDelivery(player, slots, () -> {
            assertEquals(before, items.size());
            world = data.save(new CompoundTag(), null);
        });
        var request = new Buy(token, number, lot.item());
        var receipt = CoreRepairs.buy(data, one.id(), request, core::equals, delivery, team);
        assertEquals(Shop.Result.BOUGHT, receipt.result());
        assertEquals(lot, items.getLast());
        assertEquals(receipt.coins(), SiegeData.load(world, ZOMBIES).siege().view().orElseThrow().assets().coins());
    }

    private int recover(Participant member, CompoundTag saved) {
        return ShopDelivery.recover(data.siege(), member, saved, slots);
    }

    @Test
    void firstModelReloadBetweenDebitAndDeliveryPaysOnlyTheOriginalPlayerExactlyOnce() {
        var before = player.copy();
        buy(0, STONE);
        items.clear();
        data = SiegeData.load(world, ZOMBIES);
        assertEquals(26, data.siege().view().orElseThrow().assets().coins());
        assertEquals(0, recover(two, new CompoundTag()));
        assertEquals(1, recover(one, before));
        assertEquals(List.of(STONE), items);
        items.clear();
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(0, recover(one, before.copy()));
        assertEquals(0, recover(one, player.copy()));
        assertTrue(items.isEmpty());
        assertEquals(26, data.siege().view().orElseThrow().assets().coins());
    }

    @Test
    void firstModelReloadPreservesThePurchasedSizeOnBothSidesOfEachStudy() {
        var view = data.siege().view().orElseThrow();
        data = new SiegeData(new Siege(ZOMBIES, view, 2, new Siege.History(1, 0, 0, 0, Set.of(), 3), Set.of()));
        data.siege().offerRepair(one, core, token).orElseThrow();
        var arrows = new Shop.Lot("minecraft:arrow", 16, 8);
        var moreBread = new Shop.Lot(BREAD.item(), 5, 6);
        var moreArrows = new Shop.Lot(arrows.item(), 20, 8);
        var before = player.copy();
        buy(0, BREAD);
        buy(1, arrows);
        var halfway = player.copy();
        study(data.siege(), team, RESERVES);
        buy(2, moreBread);
        study(data.siege(), team, SUPPLY);
        buy(3, moreArrows);

        data = SiegeData.load(world, ZOMBIES);
        items.clear();
        room = 4;
        assertEquals(1, recover(one, before));
        assertEquals(List.of(BREAD), items);
        room = 16;
        assertEquals(1, recover(one, before));
        assertEquals(List.of(BREAD, arrows), items);
        room = 25;
        assertEquals(2, recover(one, before));
        assertEquals(List.of(BREAD, arrows, moreBread, moreArrows), items);
        items.clear();
        room = 64;
        assertEquals(0, recover(one, before));
        assertEquals(0, recover(one, player.copy()));
        assertEquals(2, recover(one, halfway));
        assertEquals(List.of(moreBread, moreArrows), items);
        var loaded = data.siege().view().orElseThrow();
        assertEquals(8, loaded.assets().coins());
        assertTrue(Shop.catalog(loaded).containsAll(List.of(moreBread, moreArrows)));
    }

    @Test
    void multiplePurchasesSinceThePlayerSaveWaitForRoomInWholeBatches() {
        buy(0, STONE);
        var saved = player.copy();
        buy(1, STONE);
        buy(2, BREAD);
        buy(3, STONE);
        data = SiegeData.load(world, ZOMBIES);
        items.clear();
        room = 63;
        assertEquals(1, recover(one, saved));
        assertEquals(List.of(BREAD), items);
        assertEquals(0, recover(one, saved));
        room = 65;
        assertEquals(1, recover(one, saved));
        assertEquals(List.of(BREAD, STONE), items);
        room = 128;
        var next = saved.copy();
        data = SiegeData.load(world, ZOMBIES);
        assertEquals(1, recover(one, next));
        assertEquals(0, recover(one, next));
        assertEquals(List.of(BREAD, STONE, STONE), items);
        assertEquals(0, data.siege().view().orElseThrow().assets().coins());
    }

    @Test
    void noNewChargeBeforeTheEarlierBatchFitsAndOldWindowCannotBeReplayed() {
        var before = player.copy();
        buy(0, STONE);
        items.clear();
        data = SiegeData.load(world, ZOMBIES);
        var delivery = new ShopDelivery(before, slots, () -> world = data.save(new CompoundTag(), null));
        var old = new Buy(token, 0, STONE.item());
        assertEquals(Shop.Result.CLOSED, CoreRepairs.buy(data, one.id(), old, core::equals, delivery, team).result());
        var siege = data.siege();
        var fresh = siege.offerRepair(one, core, one.id()).orElseThrow();
        room = 63;
        assertEquals(0, recover(one, before));
        assertEquals(Shop.Result.NO_SPACE, siege.buy(one.id(), fresh.token(), 0, STONE.item(), delivery, team));
        assertEquals(26, siege.view().orElseThrow().assets().coins());
        room = 128;
        assertEquals(1, recover(one, before));
        assertEquals(Shop.Result.BOUGHT, siege.buy(one.id(), fresh.token(), 1, STONE.item(), delivery, team));
        assertEquals(16, siege.view().orElseThrow().assets().coins());
        data = SiegeData.load(world, ZOMBIES);
        assertEquals(0, recover(one, before));
        assertEquals(List.of(STONE, STONE), items);
    }

    @Test
    void recoveryWaitsForALivingParticipantButDoesNotReopenTheShopInBattle() {
        var before = player.copy();
        buy(0, STONE);
        items.clear();
        data = SiegeData.load(world, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertEquals(0, recover(one, before));
        assertTrue(siege.resume(one.id(), siege.battleId(), team));
        assertTrue(siege.advance(40, team));
        var away = new Participant(one.id(), Siege.Dimension.MINING, true, false, true, n -> fail(), () -> fail());
        assertEquals(0, recover(away, before));
        assertEquals(0, recover(new Participant(one.id(), Siege.Dimension.OVERWORLD, false, false, n -> fail()), before));
        assertEquals(0, recover(new Participant(one.id(), Siege.Dimension.OVERWORLD, true, true, n -> fail()), before));
        assertEquals(1, recover(one, before));
        assertEquals(0, recover(one, before));
        assertTrue(Shop.catalog(siege.view().orElseThrow()).isEmpty());
        assertEquals(List.of(STONE), items);
    }

    @Test
    void aFallenBuyerCannotClaimAShipmentAndDefeatDiscardsIt() {
        var before = player.copy();
        buy(0, STONE);
        items.clear();
        data = SiegeData.load(world, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.advance(40, team));
        assertTrue(siege.defenderDied(one));
        assertEquals(0, recover(one, before));
        assertTrue(siege.defenderDied(two));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertTrue(siege.purchases().isEmpty());
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(0, recover(one, before));
        assertTrue(items.isEmpty());
    }

    @Test
    void formatTwentyHasNoUnclaimedPurchasesAndAnotherSiegeStartsFresh() {
        buy(0, STONE);
        var next = start().save(new CompoundTag(), null);
        next.putInt("format", 20);
        next.remove("purchases");
        next.putInt("defeats", 1);
        data = SiegeData.load(next, ZOMBIES);
        assertEquals(0, recover(one, player));
        data.siege().offerRepair(one, core, token).orElseThrow();
        buy(0, STONE);
        assertEquals(2, items.size());
        assertEquals(0, recover(one, player));
    }

    @Test
    void inventoryCallbackCannotAlsoCollectTheOrderInFlight() {
        var reentrant = new ShopDelivery.Slots() {
            public boolean consume(Payment payment) { return fail(); }
            public boolean fits(Shop.Lot lot) { return slots.fits(lot); }
            public void give(Shop.Lot lot) {
                slots.give(lot);
                assertEquals(0, recover(one, player));
            }
        };
        var delivery = new ShopDelivery(player, reentrant, () -> world = data.save(new CompoundTag(), null));
        assertEquals(Shop.Result.BOUGHT, data.siege().buy(one.id(), token, 0, STONE.item(), delivery, team));
        assertEquals(List.of(STONE), items);
    }
}
