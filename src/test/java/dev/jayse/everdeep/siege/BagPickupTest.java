package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestBags.*;
import static org.junit.jupiter.api.Assertions.*;

class BagPickupTest {
    private static final String COAL = "minecraft:coal";
    private static final String IRON = "minecraft:raw_iron";
    private static final String DIAMOND = "minecraft:diamond";
    private static final String DUST = "minecraft:redstone";
    private static final String STONE = "minecraft:cobblestone";

    private static Bag.Cargo cargo(String id) {
        var tags = switch (id) {
            case IRON -> Set.of("c:raw_materials");
            case DIAMOND -> Set.of("c:gems");
            default -> Set.<String>of();
        };
        return Bag.Cargo.of(id, false, tags::contains);
    }

    private Player player = new Player();
    private final Map<String, Integer> inventory = new HashMap<>();
    private int room = 64;

    private final class Drop implements Bag.Pickup<Stack> {
        final String item;
        int left;
        int visible;

        Drop(String item, int count) {
            this.item = item;
            left = visible = count;
        }

        public int count() { return left; }
        public int slots() { return 41; }
        public Bag.Session<Stack> active() { return player.menu; }

        public void pack(Bag.Session<Stack> bag) {
            var container = player;
            if (bag != active()) {
                container = new Player();
                container.bind(bag);
            }
            for (int i = 0; i < container.slots.size() && left > 0; i++) {
                var old = container.slots.get(i);
                if (!old.item.equals(item) || old.rarity != GearRarity.COMMON || !old.contents.isEmpty()) continue;
                int moved = Math.min(64 - old.count, left);
                if (moved == 0) continue;
                container.put(i, new Stack(item, old.count + moved), cargo(item));
                left -= moved;
            }
            for (int i = 0; i < container.slots.size() && left > 0; i++) {
                if (container.slots.get(i) != EMPTY) continue;
                int moved = Math.min(64, left);
                container.put(i, new Stack(item, moved), cargo(item));
                left -= moved;
            }
        }

        public boolean addToInventory() {
            int accepted = Math.min(room, left);
            if (accepted > 0) inventory.merge(item, accepted, Integer::sum);
            room -= accepted;
            left -= accepted;
            return left == 0;
        }

        public void showRemainder() { visible = left; }

        boolean collect() { return Siege.pickUp(cargo(item), player, this); }
    }

    private void equip(int slot, Bag.Kind kind) {
        player.inventory.put(slot, new Stack(kind.path()));
    }

    private Map<String, Integer> contents(int slot) {
        player.open(slot);
        var counts = new HashMap<String, Integer>();
        for (var entry : player.slots) {
            if (entry != EMPTY) counts.merge(entry.item, entry.count, Integer::sum);
        }
        return counts;
    }

    @Test
    void scenario28OnlyMineralsGoIntoTheMinersBag() {
        equip(0, Bag.Kind.BACKPACK);
        equip(8, Bag.Kind.MINERS_BAG);
        assertTrue(new Drop(COAL, 11).collect());
        assertTrue(new Drop(IRON, 5).collect());
        assertTrue(new Drop(DIAMOND, 1).collect());
        assertTrue(new Drop(DUST, 9).collect());
        assertTrue(new Drop(STONE, 35).collect());
        assertEquals(Map.of(COAL, 11, IRON, 5, DIAMOND, 1), contents(8));
        assertEquals(Map.of(DUST, 9, STONE, 35), inventory);
        assertTrue(contents(0).isEmpty());
        player.put(0, new Stack(STONE, inventory.remove(STONE)), cargo(STONE));
        assertEquals(Map.of(STONE, 35), contents(0));
        assertEquals(Map.of(DUST, 9), inventory);
    }

    private void almostFull(int slot, int free) {
        equip(slot, Bag.Kind.MINERS_BAG);
        player.open(slot);
        int last = player.slots.size() - 1;
        for (int i = 0; i < last; i++) player.put(i, new Stack(DIAMOND, 64));
        player.put(last, new Stack(IRON, 64 - free));
    }

    @Test
    void theMenuAndSavedItemAgreeAfterPickupMovingTheBagAndRejoining() {
        equip(40, Bag.Kind.MINERS_BAG);
        equip(3, Bag.Kind.MINERS_BAG);
        player.open(40);
        player.put(4, new Stack(IRON, 4));
        assertTrue(new Drop(COAL, 8).collect());
        assertEquals(1, player.menu.open().bag().occupied(i -> player.slots.get(i) != EMPTY));
        player.open(3);
        assertTrue(new Drop(COAL, 2).collect());
        assertEquals(10, player.slots.getFirst().count);
        player.put(3, new Stack(DIAMOND, 1));
        player.inventory.put(16, player.inventory.remove(3));
        var rejoined = new Player();
        player.inventory.forEach((slot, stack) -> rejoined.inventory.put(slot, table.copy(stack)));
        player = rejoined;
        assertTrue(Siege.openBag(player, 3).isEmpty());
        assertEquals(Map.of(COAL, 10, DIAMOND, 1), contents(16));
        assertEquals(Map.of(IRON, 4), contents(40));
        assertTrue(inventory.isEmpty());
    }

    @Test
    void fillInInventorySlotOrderEvenWhenOffhandHasMoreRoom() {
        almostFull(40, 23);
        almostFull(23, 8);
        almostFull(4, 3);
        var drop = new Drop(IRON, 9);
        assertTrue(drop.collect());
        assertEquals(0, drop.left);
        assertEquals(64, contents(4).get(IRON));
        assertEquals(62, contents(23).get(IRON));
        assertEquals(41, contents(40).get(IRON));
        assertTrue(inventory.isEmpty());
        assertFalse(drop.collect());
    }

    @Test
    void aPartialPickupChangesTheVisibleWorldStackExactlyOnce() {
        almostFull(0, 3);
        almostFull(40, 4);
        room = 2;
        var drop = new Drop(IRON, 14);
        assertTrue(drop.collect());
        assertEquals(64, contents(0).get(IRON));
        assertEquals(64, contents(40).get(IRON));
        assertEquals(Map.of(IRON, 2), inventory);
        assertEquals(5, drop.left);
        assertEquals(5, drop.visible);
        assertFalse(drop.collect());
        assertEquals(5, drop.left);
        assertEquals(5, drop.visible);
        assertEquals(Map.of(IRON, 2), inventory);
    }

    @Test
    void manualCargoAndPortableStorageNeverUseAutomaticSpace() {
        equip(0, Bag.Kind.MINERS_BAG);
        equip(1, Bag.Kind.BACKPACK);
        room = 0;
        var gem = new Drop(DIAMOND, 3);
        assertFalse(Siege.pickUp(Bag.Cargo.of(DIAMOND, true, tag -> true), player, gem));
        var artifact = new Drop("everdeep:feather", 1);
        assertFalse(Siege.pickUp(Bag.Cargo.of(artifact.item, false, "everdeep:artifacts"::equals), player, artifact));
        assertFalse(Siege.pickUp(Bag.Cargo.of(DUST, false, "c:gems"::equals), player, new Drop(DUST, 9)));
        assertFalse(new Drop(STONE, 32).collect());
        assertEquals(3, gem.left);
        assertEquals(1, artifact.left);
        assertTrue(contents(0).isEmpty());
        assertTrue(contents(1).isEmpty());
    }

    @Test
    void aMineralCanLeaveOnlyTheExcessWhenAllOrdinarySlotsAreFull() {
        almostFull(4, 1);
        room = 0;
        var drop = new Drop(IRON, 3);
        assertTrue(drop.collect());
        assertEquals(2, drop.visible);
        assertEquals(64, contents(4).get(IRON));
        assertTrue(inventory.isEmpty());
        assertFalse(drop.collect());
        assertEquals(2, drop.left);
    }

    @Test
    void theNextPlayerOnlyReceivesWhatTheFirstOneLeftOnTheGround() {
        almostFull(3, 2);
        room = 0;
        var first = player;
        var drop = new Drop(IRON, 12);
        assertTrue(drop.collect());
        assertEquals(10, drop.visible);
        player = new Player();
        equip(3, Bag.Kind.MINERS_BAG);
        assertTrue(drop.collect());
        assertEquals(0, drop.left);
        assertEquals(Map.of(IRON, 10), contents(3));
        player = first;
        assertFalse(drop.collect());
        assertEquals(64, contents(3).get(IRON));
        assertTrue(inventory.isEmpty());
    }

    @Test
    void partialOrdinaryPickupUpdatesTheRemainderEvenWhenTheInventoryReportsFalse() {
        equip(1, Bag.Kind.BACKPACK);
        room = 1;
        var drop = new Drop(STONE, 32);
        assertTrue(drop.collect());
        assertEquals(Map.of(STONE, 1), inventory);
        assertTrue(contents(1).isEmpty());
        assertEquals(31, drop.left);
        assertEquals(31, drop.visible);
    }

    @Test
    void mergeIntoTheExistingStackBeforeFillingAnEarlierEmptySlot() {
        equip(0, Bag.Kind.MINERS_BAG);
        player.open(0);
        player.put(4, new Stack(IRON, 4));
        assertTrue(new Drop(IRON, 2).collect());
        player.open(0);
        assertEquals(1, player.menu.open().bag().occupied(i -> player.slots.get(i) != EMPTY));
        assertSame(EMPTY, player.slots.getFirst());
        assertEquals(6, player.slots.get(4).count);
        assertTrue(new Drop(IRON, 60).collect());
        player.open(0);
        assertEquals(64, player.slots.get(4).count);
        assertEquals(2, player.slots.getFirst().count);
        assertEquals(Map.of(IRON, 66), contents(0));
    }
}
