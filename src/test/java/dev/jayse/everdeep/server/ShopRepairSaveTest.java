package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Pay;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.CoreRepair.Result;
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
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.study;
import static dev.jayse.everdeep.siege.Research.Technology.*;
import static org.junit.jupiter.api.Assertions.*;

class ShopRepairSaveTest {
    private static final Shop.Lot IRON = new Shop.Lot("minecraft:iron_ingot", 1, 10);
    private static final Shop.Lot BREAD = new Shop.Lot("minecraft:bread", 4, 6);
    private final Cell core = new Cell(0, 70, 0);
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(one, two);
    private final Sack first = new Sack();
    private final Sack second = new Sack();
    private CompoundTag savedWorld;

    private enum Save { BEFORE_ORDER, AFTER_ORDER, AFTER_REPAIR }
    private static class Interrupted extends RuntimeException {}

    private static class Sack implements ShopDelivery.Slots {
        private CompoundTag player = new CompoundTag();
        private final List<Shop.Lot> inventory = new ArrayList<>();
        private CompoundTag savedPlayer = player.copy();
        private List<Shop.Lot> savedInventory = List.of();

        public boolean fits(Shop.Lot lot) { return true; }
        public void give(Shop.Lot lot) { inventory.add(lot); }
        public boolean consume(Payment payment) {
            assertEquals(Payment.IRON, payment);
            return inventory.remove(IRON);
        }

        void save() {
            savedPlayer = player.copy();
            savedInventory = List.copyOf(inventory);
        }

        void load() {
            player = savedPlayer.copy();
            inventory.clear();
            inventory.addAll(savedInventory);
        }
    }

    private SiegeData start() {
        return start(16);
    }

    private SiegeData start(int coins) {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(coins, Set.of(IRON.item()), Map.of());
        var view = new Siege.View(core, 400, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view);
        for (var member : team) siege.offerRepair(member, core, member.id()).orElseThrow();
        return new SiegeData(siege);
    }

    @ParameterizedTest
    @EnumSource(Save.class)
    void firstModelAnIngotUsedForRepairNeverReturnsDuringAnotherPlayersPurchase(Save save) {
        var data = start();
        data.repairs.queue(one.id(), new Buy(one.id(), 0, IRON.item()));
        data.repairs.queue(one.id(), new Pay(one.id(), Payment.IRON.ordinal()));
        data.repairs.queue(two.id(), new Buy(two.id(), 0, BREAD.item()));
        assertThrows(Interrupted.class, () -> data.repairs.process(data, team, id -> {
            var sack = id.equals(one.id()) ? first : second;
            var delivery = new ShopDelivery(sack.player, sack, () -> {
                savedWorld = data.save(new CompoundTag(), null);
                if (sack == second) throw new Interrupted();
            });
            return new CoreRepairs.Customer(core::equals, delivery,
                    receipt -> { if (save == Save.AFTER_ORDER) first.save(); },
                    result -> { if (save == Save.AFTER_REPAIR) first.save(); });
        }));
        assertTrue(first.inventory.isEmpty());
        assertTrue(second.inventory.isEmpty());
        for (int load = 0; load < 2; load++) {
            var siege = SiegeData.load(savedWorld, ZOMBIES).siege();
            assertEquals(500, siege.view().orElseThrow().health());
            assertEquals(0, siege.view().orElseThrow().assets().coins());
            first.load();
            second.load();
            assertEquals(0, ShopDelivery.recover(siege, one, first.player, first));
            assertTrue(first.inventory.isEmpty());
            assertEquals(load == 0 ? 1 : 0, ShopDelivery.recover(siege, two, second.player, second));
            assertEquals(List.of(BREAD), second.inventory);
            first.save();
            second.save();
        }
    }

    @Test
    void firstModelAfterRestartOneIngotCoversTheLastSeventyAboveBaseHealth() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var bonus = WaveRewards.Bonus.CORE;
        var view = new Siege.View(core, 1030, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), new WaveRewards(Map.of(bonus, 1), bonus, Map.of()), BaseAssets.EMPTY);
        var siege = new Siege(ZOMBIES, view, 2, new Siege.History(1, 0, 0, 0, Set.of(), 4), Set.of());
        for (var tech : List.of(STRONG_SHELL, FORTIFICATION, FIELD_REPAIR)) study(siege, team, tech);
        var old = new UUID(3, 5);
        assertEquals(100, siege.offerRepair(one, core, old).orElseThrow().efficiency());
        assertTrue(siege.advance(40, team));
        var data = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES);
        assertEquals(1130, data.siege().view().orElseThrow().health());
        first.inventory.add(IRON);
        second.inventory.add(IRON);
        data.repairs.queue(one.id(), new Pay(old, Payment.IRON.ordinal()));
        for (var member : team) {
            assertEquals(75, data.siege().offerRepair(member, core, member.id()).orElseThrow().efficiency());
            data.repairs.queue(member.id(), new Pay(member.id(), Payment.IRON.ordinal()));
        }
        var replies = new ArrayList<Result>();
        data.repairs.process(data, team, id -> {
            var sack = id.equals(one.id()) ? first : second;
            var inventory = new ShopDelivery(sack.player, sack, () -> savedWorld = data.save(new CompoundTag(), null));
            return new CoreRepairs.Customer(core::equals, inventory, receipt -> fail(), replies::add);
        });
        assertEquals(List.of(Result.CLOSED, Result.REPAIRED, Result.FULL), replies);
        assertTrue(first.inventory.isEmpty());
        assertEquals(List.of(IRON), second.inventory);
        var loaded = SiegeData.load(savedWorld, ZOMBIES).siege().view().orElseThrow();
        assertEquals(1200, loaded.maxHealth());
        assertEquals(1200, loaded.health());
    }

    @Test
    void aMaterialRepairCannotConsumeTheNextPurchaseBeforeDelivery() {
        var data = start();
        first.inventory.add(IRON);
        data.repairs.queue(one.id(), new Pay(one.id(), Payment.IRON.ordinal()));
        data.repairs.process(data, team, id -> new CoreRepairs.Customer(core::equals,
                new ShopDelivery(first.player, first, () -> {}), receipt -> fail(), result -> {}));
        var token = new UUID(3, 5);
        data.siege().offerRepair(one, core, token).orElseThrow();
        var delivery = new ShopDelivery(first.player, first, () -> {
            savedWorld = data.save(new CompoundTag(), null);
            throw new Interrupted();
        });
        assertThrows(Interrupted.class, () -> data.siege().buy(one.id(), token, 0, IRON.item(), delivery, team));
        first.load();
        var siege = SiegeData.load(savedWorld, ZOMBIES).siege();
        assertEquals(500, siege.view().orElseThrow().health());
        assertEquals(6, siege.view().orElseThrow().assets().coins());
        assertEquals(1, ShopDelivery.recover(siege, one, first.player, first));
        assertEquals(List.of(IRON), first.inventory);
    }

    @Test
    void twoMaterialRepairsAndThreePurchasesLeaveOnlyTheUnspentBatch() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(30, Set.of(IRON.item()), Map.of());
        var view = new Siege.View(core, 400, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view);
        var data = new SiegeData(siege);
        for (int i = 0; i < 3; i++) {
            var token = new UUID(6, i);
            siege.offerRepair(one, core, token).orElseThrow();
            data.repairs.queue(one.id(), new Buy(token, 0, IRON.item()));
            if (i < 2) data.repairs.queue(one.id(), new Pay(token, Payment.IRON.ordinal()));
            data.repairs.process(data, team, id -> new CoreRepairs.Customer(core::equals,
                    new ShopDelivery(first.player, first, () -> savedWorld = data.save(new CompoundTag(), null)),
                    receipt -> assertEquals(Shop.Result.BOUGHT, receipt.result()), result -> {}));
        }
        assertEquals(List.of(IRON), first.inventory);
        var restored = SiegeData.load(savedWorld, ZOMBIES).siege();
        first.load();
        assertEquals(600, restored.view().orElseThrow().health());
        assertEquals(0, restored.view().orElseThrow().assets().coins());
        assertEquals(1, ShopDelivery.recover(restored, one, first.player, first));
        assertEquals(List.of(IRON), first.inventory);
        assertEquals(0, ShopDelivery.recover(restored, one, first.player, first));
        assertEquals(List.of(IRON), first.inventory);
    }

    private void processUntilBread(SiegeData data) {
        data.repairs.process(data, team, id -> {
            var sack = id.equals(one.id()) ? first : second;
            var delivery = new ShopDelivery(sack.player, sack, () -> {
                savedWorld = data.save(new CompoundTag(), null);
                if (sack == second) throw new Interrupted();
            });
            return new CoreRepairs.Customer(core::equals, delivery,
                    receipt -> assertEquals(Shop.Result.BOUGHT, receipt.result()), result -> {});
        });
    }

    private Siege interruptBread(SiegeData data) {
        data.repairs.queue(two.id(), new Buy(two.id(), 0, BREAD.item()));
        assertThrows(Interrupted.class, () -> processUntilBread(data));
        first.load();
        second.load();
        var siege = SiegeData.load(savedWorld, ZOMBIES).siege();
        assertEquals(0, siege.view().orElseThrow().assets().coins());
        assertEquals(1, ShopDelivery.recover(siege, two, second.player, second));
        assertEquals(List.of(BREAD), second.inventory);
        return siege;
    }

    @Test
    void eachRepairCanOnlyOffsetOrdersReceivedByThen() {
        var data = start(36);
        data.repairs.queue(one.id(), new Buy(one.id(), 0, IRON.item()));
        processUntilBread(data);
        assertTrue(first.inventory.remove(IRON));
        first.save();
        first.inventory.add(IRON);
        data.repairs.queue(one.id(), new Pay(one.id(), Payment.IRON.ordinal()));
        processUntilBread(data);
        var token = new UUID(6, 8);
        data.siege().offerRepair(one, core, token).orElseThrow();
        data.repairs.queue(one.id(), new Buy(token, 0, IRON.item()));
        data.repairs.queue(one.id(), new Buy(token, 1, IRON.item()));
        data.repairs.queue(one.id(), new Pay(token, Payment.IRON.ordinal()));
        processUntilBread(data);
        assertEquals(List.of(IRON), first.inventory);
        var siege = interruptBread(data);
        assertEquals(600, siege.view().orElseThrow().health());
        assertEquals(1, ShopDelivery.recover(siege, one, first.player, first));
        assertEquals(List.of(IRON), first.inventory);
        assertEquals(0, ShopDelivery.recover(siege, one, first.player, first));
    }

    @Test
    void loadingAPausedSiegeCannotChargeANewIngotAfterResume() {
        var data = start(6);
        first.inventory.add(IRON);
        data.repairs.queue(one.id(), new Pay(one.id(), Payment.IRON.ordinal()));
        var siege = interruptBread(data);
        assertEquals(500, siege.view().orElseThrow().health());
        assertTrue(siege.pauseIfNeeded(List.of()));
        siege.onJoin(one);
        assertEquals(0, ShopDelivery.recover(siege, one, first.player, first));
        assertTrue(siege.resume(one.id(), siege.battleId(), team));
        first.inventory.add(IRON);
        assertEquals(0, ShopDelivery.recover(siege, one, first.player, first));
        assertEquals(List.of(IRON), first.inventory);
    }

    @Test
    void firstModelAllFiveStepOrdersOfBuyingAndRepairingSurviveEachPlayerSavePoint() {
        for (int sequence = 0; sequence < 32; sequence++) {
            for (int save = 0; save <= 5; save++) {
                checkOrders(sequence, save);
            }
        }
    }

    private void checkOrders(int sequence, int save) {
        var sack = new Sack();
        int purchases = Integer.bitCount(sequence);
        var data = start(10 * purchases);
        var token = one.id();
        long number = 0;
        for (int step = 0; step < 5; step++) {
            if ((sequence & (1 << step)) != 0) {
                data.repairs.queue(one.id(), new Buy(token, number++, IRON.item()));
            } else {
                if (sack.inventory.isEmpty()) sack.inventory.add(IRON);
                data.repairs.queue(one.id(), new Pay(token, Payment.IRON.ordinal()));
            }
            data.repairs.process(data, team, id -> new CoreRepairs.Customer(core::equals,
                    new ShopDelivery(sack.player, sack, () -> {}), receipt -> assertEquals(Shop.Result.BOUGHT, receipt.result()),
                    result -> assertEquals(Result.REPAIRED, result)));
            if (data.siege().repairOffer(one.id()).isEmpty()) {
                token = new UUID(7, step);
                number = 0;
                data.siege().offerRepair(one, core, token).orElseThrow();
            }
            if (save == step + 1) sack.save();
        }
        var expected = List.copyOf(sack.inventory);
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege();
        assertEquals(0, restored.view().orElseThrow().assets().coins());
        assertEquals(400 + (5 - purchases) * 100, restored.view().orElseThrow().health());
        sack.load();
        ShopDelivery.recover(restored, one, sack.player, sack);
        assertEquals(expected, sack.inventory, "sequence " + sequence + ", save after " + save);
        assertEquals(0, ShopDelivery.recover(restored, one, sack.player, sack));
        assertEquals(expected, sack.inventory);
    }

    @ParameterizedTest
    @CsvSource({"2,2,1,0,0,0,1", "4,3,2,1,1,1,2", "2,2,1,2,2,1,0", "2,2,0,0,0,0,2"})
    void format21HonorsTheSavedLimitOnShopPaymentsBeforeAndAfterResaving(
            long paid, long spent, long fromShop, long playerPaid, long playerSpent, long playerFromShop, int due) {
        var world = start(0).save(new CompoundTag(), null);
        world.putInt("format", 21);
        var order = new CompoundTag();
        order.putUUID("player", one.id());
        order.putLong("battle", 1);
        order.putInt("siege", 0);
        order.putString("item", IRON.item());
        order.putInt("count", 1);
        order.putInt("price", 10);
        order.putLong("paid", paid);
        var purchases = new ListTag();
        purchases.add(order);
        world.put("purchases", purchases);
        var cost = new CompoundTag();
        cost.putUUID("player", one.id());
        cost.putInt("siege", 0);
        cost.putString("payment", "IRON");
        cost.putLong("spent", spent);
        cost.putLong("received", paid);
        cost.putLong("fromShop", fromShop);
        var expenses = new ListTag();
        expenses.add(cost);
        world.put("repairExpenses", expenses);

        var receipt = new CompoundTag();
        receipt.putInt("siege", 0);
        receipt.putLong("minecraft:iron_ingot/1/10", playerPaid);
        receipt.putLong("minecraft:iron_ingot", playerSpent);
        receipt.putLong("minecraft:iron_ingot/spentFromShop", playerFromShop);
        var playerTag = new CompoundTag();
        playerTag.put("everdeep_purchases", receipt);
        first.player.put(Player.PERSISTED_NBT_TAG, playerTag);
        first.save();
        for (int reload = 0; reload < 2; reload++) {
            var data = SiegeData.load(world, ZOMBIES);
            first.load();
            assertEquals(due, ShopDelivery.recover(data.siege(), one, first.player, first));
            assertEquals(0, ShopDelivery.recover(data.siege(), one, first.player, first));
            assertEquals(due, first.inventory.size());
            world = data.save(new CompoundTag(), null);
        }
    }
}
