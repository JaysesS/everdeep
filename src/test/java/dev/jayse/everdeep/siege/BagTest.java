package dev.jayse.everdeep.siege;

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
        final Map<Integer, String> contents = new HashMap<>();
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
            result.contents.putAll(item.contents);
            return result;
        }
        public void setRarity(Stack item, GearRarity rarity) { item.rarity = rarity; }
    };

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void openPackUpgradeAndReopenEachRarityWithTheSamePossessions(Bag.Kind kind) {
        var item = new Stack(kind.path());
        var other = new Stack(kind.path());
        var expected = new HashMap<Integer, String>();
        int[] capacities = kind == Bag.Kind.MINERS_BAG ? new int[]{9, 18, 27, 36, 45} : new int[]{18, 27, 36, 45, 54};
        var levels = List.of(GearRarity.COMMON, GearRarity.UNCOMMON, GearRarity.RARE, GearRarity.EPIC, GearRarity.LEGENDARY);
        for (int step = 0; step < levels.size(); step++) {
            var bag = table.bag(item);
            assertEquals(levels.get(step), bag.rarity());
            assertEquals(capacities[step], bag.slots());
            assertEquals(expected, item.contents);
            assertTrue(bag.accepts(Bag.Cargo.MINERAL));
            item.contents.put(bag.slots() - 1, "diamond x" + (step + 1));
            expected.put(capacities[step] - 1, "diamond x" + (step + 1));
            if (step == 4) {
                assertTrue(bag.rarity().upgradeMaterial().isEmpty());
                assertTrue(Siege.upgradeBag(List.of(item, new Stack("minecraft:netherite_ingot")), table).isEmpty());
                assertEquals(expected, item.contents);
                break;
            }
            var material = new Stack(bag.rarity().upgradeMaterial().orElseThrow());
            var grid = step % 2 == 0 ? List.of(item, material) : List.of(material, item);
            var upgraded = Siege.upgradeBag(grid, table).orElseThrow();
            assertEquals(levels.get(step), item.rarity);
            assertEquals(expected, item.contents);
            assertEquals(kind.path(), upgraded.item);
            assertEquals(GearRarity.COMMON, other.rarity);
            assertTrue(other.contents.isEmpty());
            item = upgraded;
        }
    }

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void onlyOneBagAndTheCurrentMaterialProduceAnUpgrade(Bag.Kind kind) {
        var item = new Stack(kind.path());
        var material = new Stack(item.rarity.upgradeMaterial().orElseThrow());
        var second = new Stack(Bag.Kind.BACKPACK.path());
        item.contents.put(3, "raw iron x12");
        assertTrue(Siege.upgradeBag(List.of(item), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(second, item), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(item, new Stack("minecraft:cobblestone")), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(item, material, material), table).isEmpty());
        assertTrue(Siege.upgradeBag(List.of(material, material), table).isEmpty());
        var upgraded = Siege.upgradeBag(List.of(item, material), table).orElseThrow();
        assertTrue(Siege.upgradeBag(List.of(upgraded, material), table).isEmpty());
        assertEquals(Map.of(3, "raw iron x12"), item.contents);
        assertEquals(Map.of(3, "raw iron x12"), upgraded.contents);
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
