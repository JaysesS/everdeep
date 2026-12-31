package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class BagTest {
    private static final class Stack {
        final String item;
        final List<Stack> contents = new ArrayList<>();
        GearRarity rarity = GearRarity.COMMON;

        Stack(String item) {
            this.item = item;
        }
    }

    private final Bag.Crafting<Stack> table = new Bag.Crafting<>() {
        public Bag bag(Stack item) {
            for (var kind : Bag.Kind.values()) {
                if (kind.path().equals(item.item)) return new Bag(kind, item.rarity);
            }
            return null;
        }
        public String id(Stack item) { return item.item; }
        public Stack copy(Stack item) {
            var result = new Stack(item.item);
            result.rarity = item.rarity;
            result.contents.addAll(item.contents);
            return result;
        }
        public void setRarity(Stack item, GearRarity rarity) { item.rarity = rarity; }
    };

    private static final Stack EMPTY = new Stack("air");

    private final class Player implements Bag.Owner<Stack> {
        final Map<Integer, Stack> inventory = new HashMap<>();
        Bag.Session<Stack> menu;
        List<Stack> slots;
        Runnable changed;

        public Stack item(int slot) { return inventory.getOrDefault(slot, EMPTY); }
        public Bag bag(Stack item) { return table.bag(item); }
        public List<Stack> contents(Stack item) { return List.copyOf(item.contents); }
        public void save(Stack item, List<Stack> contents) {
            item.contents.clear();
            item.contents.addAll(contents);
        }

        void open(int held) {
            menu = Siege.openBag(this, held).orElseThrow();
            slots = new ArrayList<>(Collections.nCopies(menu.open().bag().slots(), EMPTY));
            changed = null;
            menu.bind(slots, notify -> changed = notify);
        }

        void put(int slot, Stack stack) {
            assertTrue(menu.open().bag().accepts(Bag.Cargo.MINERAL));
            slots.set(slot, stack);
            changed.run();
        }

        void check(Bag.Kind kind, GearRarity rarity, List<Stack> expected, int used) {
            var bag = menu.open().bag();
            assertTrue(menu.valid());
            assertEquals(kind, bag.kind());
            assertEquals(rarity, bag.rarity());
            assertEquals(expected, slots);
            assertEquals(used, bag.occupied(index -> slots.get(index) != EMPTY));
        }
    }

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void openPackUpgradeAndReopenEachRarityWithTheSamePossessions(Bag.Kind kind) {
        var player = new Player();
        player.inventory.put(4, new Stack(kind.path()));
        player.inventory.put(40, new Stack(kind.path()));
        int[] capacities = kind == Bag.Kind.MINERS_BAG ? new int[]{9, 18, 27, 36, 45} : new int[]{18, 27, 36, 45, 54};
        var levels = List.of(GearRarity.COMMON, GearRarity.UNCOMMON, GearRarity.RARE, GearRarity.EPIC, GearRarity.LEGENDARY);
        var other = new ArrayList<>(Collections.nCopies(capacities[0], EMPTY));
        other.set(2, new Stack("coal x13"));
        player.open(40);
        player.put(2, other.get(2));
        var expected = new ArrayList<Stack>();
        for (int step = 0; step < levels.size(); step++) {
            expected.addAll(Collections.nCopies(capacities[step] - expected.size(), EMPTY));
            player.open(4);
            player.check(kind, levels.get(step), expected, step);
            int last = capacities[step] - 1;
            expected.set(last, new Stack("diamond x" + (step + 1)));
            player.put(last, expected.get(last));
            player.open(40);
            player.check(kind, GearRarity.COMMON, other, 1);
            player.open(4);
            player.check(kind, levels.get(step), expected, step + 1);
            var item = player.item(4);
            var rarity = player.menu.open().bag().rarity();
            if (step == 4) {
                assertTrue(rarity.upgradeMaterial().isEmpty());
                assertTrue(Siege.upgradeBag(List.of(item, new Stack("minecraft:netherite_ingot")), table).isEmpty());
                player.open(4);
                player.check(kind, GearRarity.LEGENDARY, expected, 5);
                break;
            }
            var material = new Stack(rarity.upgradeMaterial().orElseThrow());
            var grid = step % 2 == 0 ? List.of(item, material) : List.of(material, item);
            var upgraded = Siege.upgradeBag(grid, table).orElseThrow();
            assertEquals(levels.get(step), item.rarity);
            assertEquals(expected, item.contents);
            player.inventory.put(4, upgraded);
            assertFalse(player.menu.valid());
        }
    }

    @Test
    void aReplacedBagInvalidatesItsOldMenuAndDoesNotSaveLateChanges() {
        var player = new Player();
        assertTrue(Siege.openBag(player, 0).isEmpty());
        player.inventory.put(0, new Stack(Bag.Kind.BACKPACK.path()));
        player.open(0);
        player.put(0, new Stack("coal"));
        player.inventory.put(1, player.item(0));
        player.inventory.put(0, new Stack(Bag.Kind.BACKPACK.path()));
        player.slots.set(0, EMPTY);
        player.changed.run();
        player.open(0);
        assertSame(EMPTY, player.slots.getFirst());
        player.open(1);
        assertEquals("coal", player.slots.getFirst().item);
    }

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void onlyOneBagAndTheCurrentMaterialProduceAnUpgrade(Bag.Kind kind) {
        var item = new Stack(kind.path());
        var material = new Stack(item.rarity.upgradeMaterial().orElseThrow());
        var second = new Stack(Bag.Kind.BACKPACK.path());
        var ore = new Stack("raw iron x12");
        item.contents.add(ore);
        assertTrue(Siege.upgradeBag(List.of(item), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(second, item), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(item, new Stack("minecraft:cobblestone")), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(item, material, material), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(material, material), table).isEmpty());
        var upgraded = Siege.upgradeBag(List.of(item, material), table).orElseThrow();
        assertTrue(Siege.upgradeBag(List.of(upgraded, material), table).isEmpty());
        assertEquals(List.of(ore), item.contents);
        assertEquals(List.of(ore), upgraded.contents);
    }

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void neitherHandAllowsTheBagToMoveOrAnotherContainerToBeAdded(Bag.Kind kind) {
        for (var rarity : GearRarity.values()) {
            var bag = new Bag(kind, rarity);
            for (int held : List.of(0, 8, 40)) {
                var open = bag.open(held);
                assertFalse(open.canMove(held));
                assertTrue(open.canMove(1));
                assertFalse(open.canSwap(1, held));
                assertFalse(open.canSwap(held, 1));
                assertTrue(open.canSwap(1, 2));
                assertFalse(bag.accepts(Bag.Cargo.STORAGE));
                assertTrue(bag.accepts(Bag.Cargo.ARTIFACT));
                assertTrue(bag.accepts(Bag.Cargo.MINERAL));
                assertEquals(kind == Bag.Kind.BACKPACK, bag.accepts(Bag.Cargo.OTHER));
            }
        }
    }

    @Test
    void theDisplayedCountIgnoresEmptySlotsBetweenStacks() {
        var bag = new Bag(Bag.Kind.BACKPACK, GearRarity.LEGENDARY);
        assertEquals(0, bag.occupied(slot -> false));
        assertEquals(2, bag.occupied(slot -> slot == 1 || slot == 53));
        assertEquals(54, bag.occupied(slot -> true));
    }
}
