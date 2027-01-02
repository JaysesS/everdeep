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

class ShopUnlockTest {
    private static final String CROSSBOW = "minecraft:crossbow";
    private static final String IRON = "minecraft:iron_ingot";
    private static final String COPPER = "minecraft:copper_ingot";
    private static final String DUST = "minecraft:redstone";
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);
    private final UUID token = new UUID(2, 1);
    private final List<Shop.Lot> given = new ArrayList<>();
    private final Shop.Inventory inventory = new Shop.Inventory() {
        public boolean fits(Shop.Order order) { return true; }
        public void give(Shop.Order order) { given.add(order.lot()); }
    };

    private Siege preparing() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(60, Set.of(), Map.of());
        var view = new Siege.View(core, 1000, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var siege = new Siege(ZOMBIES, view);
        siege.offerRepair(two, core, token, false).orElseThrow();
        return siege;
    }

    @Test
    void firstModelLetsTheOtherPlayerBuyANewlyCraftedCrossbowUntilBattle() {
        var siege = preparing();
        assertEquals(UNAVAILABLE, siege.buy(two.id(), token, 0, CROSSBOW, inventory, team));
        assertEquals(4, Shop.catalog(siege.view().orElseThrow()).size());
        assertTrue(siege.producedBy(one.id(), CROSSBOW, team));
        assertEquals(left, right);
        var crossbow = new Shop.Lot(CROSSBOW, 1, 30);
        assertEquals(crossbow, Shop.catalog(right.getLast().view()).getLast());
        assertEquals(BOUGHT, siege.buy(two.id(), token, 1, CROSSBOW, inventory, team));
        assertEquals(List.of(crossbow), given);
        assertEquals(30, left.getLast().view().assets().coins());
        assertEquals(Set.of(CROSSBOW), right.getLast().view().assets().shop());
        assertTrue(siege.advance(40, team));
        assertTrue(Shop.catalog(right.getLast().view()).isEmpty());
        assertEquals(CLOSED, siege.buy(two.id(), token, 2, CROSSBOW, inventory, team));
        assertEquals(30, siege.view().orElseThrow().assets().coins());
        assertEquals(List.of(crossbow), given);
    }

    @Test
    void firstModelOffersOnlyFinishedProductsAndSellsThemAtTheBatchPrice() {
        var siege = preparing();
        var miner = new Participant(one.id(), Siege.Dimension.MINING, true, false, left::add);
        var split = List.of(miner, two);
        for (String id : List.of("minecraft:raw_iron", "minecraft:raw_copper", "minecraft:redstone_ore",
                "minecraft:tripwire_hook", "minecraft:arrow")) {
            assertFalse(siege.producedBy(miner.id(), id, split));
        }
        assertTrue(left.isEmpty());
        assertTrue(siege.producedBy(miner.id(), DUST, split));
        assertEquals(Set.of(DUST), right.getLast().view().assets().shop());
        assertTrue(siege.produced(COPPER, split));
        assertTrue(siege.produced(IRON, split));
        assertFalse(siege.produced(IRON, split));
        assertFalse(siege.producedBy(two.id(), COPPER, split));
        assertEquals(3, left.size());
        assertEquals(left, right);
        var parts = List.of(new Shop.Lot(IRON, 1, 10), new Shop.Lot(COPPER, 1, 6), new Shop.Lot(DUST, 4, 8));
        assertEquals(parts, Shop.catalog(left.getLast().view()).subList(4, 7));
        for (int i = 0; i < parts.size(); i++) {
            assertEquals(BOUGHT, siege.buy(two.id(), token, i, parts.get(i).item(), inventory, split));
        }
        assertEquals(parts, given);
        assertEquals(36, right.getLast().view().assets().coins());
        assertEquals(60, left.getLast().view().assets().earned());
        assertEquals(Set.of(IRON, COPPER, DUST), left.getLast().view().assets().shop());
        assertEquals(left, right);
    }

    @Test
    void preSiegeStocksAndAFormerSiegeDoNotUnlockGoodsForANewCore() {
        var siege = new Siege(ZOMBIES);
        assertFalse(siege.producedBy(one.id(), CROSSBOW, team));
        assertFalse(siege.produced(IRON, team));
        var site = new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        };
        var target = new Siege.Target(core, new Cell(0, 69, 0));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, team));
        var start = siege.view().orElseThrow();
        assertTrue(start.assets().shop().isEmpty());
        assertTrue(siege.producedBy(one.id(), CROSSBOW, team));
        assertTrue(siege.advance(start.ticksLeft(), team));
        assertTrue(siege.produced(IRON, team));
        assertTrue(Shop.catalog(left.getLast().view()).isEmpty());
        assertTrue(siege.defenderDied(one));
        assertFalse(siege.producedBy(one.id(), COPPER, team));
        assertTrue(siege.defenderDied(two));
        assertFalse(siege.produced(COPPER, team));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        TestWaves.finishRewards(siege, team);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, team));
        assertEquals(Shop.catalog(start), Shop.catalog(right.getLast().view()));
        assertEquals(BaseAssets.EMPTY, left.getLast().view().assets());
    }

    @Test
    void onlyParticipantsCanProduceGoodsWhileASiegeIsRunning() {
        var siege = preparing();
        assertFalse(siege.producedBy(one.id(), CROSSBOW, List.of(two)));
        for (var absent : List.of(
                new Participant(one.id(), Siege.Dimension.OVERWORLD, true, true, n -> fail()),
                new Participant(one.id(), Siege.Dimension.OVERWORLD, false, false, n -> fail()),
                new Participant(one.id(), Siege.Dimension.MINING, true, false, true, n -> fail(), () -> {}))) {
            assertFalse(siege.producedBy(one.id(), CROSSBOW, List.of(absent, two)));
        }
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.producedBy(one.id(), DUST, team));
        assertFalse(siege.produced(IRON, team));
        assertTrue(siege.resume(two.id(), siege.battleId(), team));
        assertTrue(siege.advance(40, List.of(two)));
        assertFalse(siege.producedBy(one.id(), CROSSBOW, team));
        assertTrue(siege.view().orElseThrow().assets().shop().isEmpty());
        assertTrue(siege.producedBy(two.id(), CROSSBOW, team));
        assertTrue(Shop.catalog(left.getLast().view()).isEmpty());
    }

    @Test
    void passingAndPickingUpTheSameOldCrossbowDoesNotCountAsCrafting() {
        var siege = preparing();
        var owner = new TestBags.Player();
        var recipient = new TestBags.Player();
        var crossbow = new TestBags.Stack(CROSSBOW);
        owner.inventory.put(0, crossbow);
        for (var player : List.of(recipient, recipient, owner)) {
            var dropped = owner.inventory.isEmpty() ? recipient.inventory.remove(0) : owner.inventory.remove(0);
            assertSame(crossbow, dropped);
            var cargo = Bag.Cargo.of(dropped.item, false, tag -> false);
            assertTrue(Siege.pickUp(cargo, player, new Bag.Pickup<>() {
                public int count() { return player.inventory.isEmpty() ? 1 : 0; }
                public int slots() { return player.slots(); }
                public Bag.Session<TestBags.Stack> active() { return player.menu; }
                public void pack(Bag.Session<TestBags.Stack> bag) { fail(); }
                public boolean addToInventory() { return player.inventory.putIfAbsent(0, dropped) == null; }
                public void showRemainder() { fail(); }
            }));
            assertSame(crossbow, player.item(0));
            assertTrue(siege.view().orElseThrow().assets().shop().isEmpty());
        }
        assertEquals(UNAVAILABLE, siege.buy(two.id(), token, 0, CROSSBOW, inventory, team));
        assertTrue(given.isEmpty());
        assertTrue(left.isEmpty());
        assertTrue(right.isEmpty());
    }

    @Test
    void battleProductionIsAvailableToBothAtTheNextPreparation() {
        var siege = preparing();
        assertTrue(siege.advance(40, team));
        assertTrue(siege.producedBy(one.id(), CROSSBOW, team));
        assertTrue(siege.produced(IRON, team));
        assertTrue(Shop.catalog(right.getLast().view()).isEmpty());
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            var id = new UUID(3, enemies.size());
            enemies.add(id);
            return id;
        }));
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        for (var player : team) assertTrue(siege.vote(2, player.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        var next = right.getLast().view();
        assertEquals(Siege.Stage.PREPARATION, next.stage());
        assertEquals(3, next.wave().number());
        assertEquals(Set.of(CROSSBOW, IRON), next.assets().shop());
        assertEquals(Shop.catalog(next), Shop.catalog(left.getLast().view()));
        var newWindow = siege.offerRepair(two, core, two.id(), false).orElseThrow();
        assertEquals(BOUGHT, siege.buy(two.id(), newWindow.token(), 0, IRON, inventory, team));
        assertEquals(IRON, given.getFirst().item());
    }
}
