package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.inventory.ClickType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.Artifacts.Return.*;
import static net.minecraft.world.inventory.ClickType.*;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactTransfersTest implements Artifacts.Inventory<ArtifactTransfersTest.Item> {
    record Item(Artifacts.Kind kind, GearRarity rarity, List<Item> bag, int count) {
        Item(Artifacts.Kind kind, GearRarity rarity, List<Item> bag) { this(kind, rarity, bag, 1); }
    }
    private final Map<Integer, Item> inventory = new HashMap<>();
    private final Item feather = new Item(Artifacts.Kind.FEATHER, GearRarity.LEGENDARY, null);
    private final Item spare = new Item(Artifacts.Kind.FEATHER, GearRarity.COMMON, null);
    private final Item ore = new Item(null, null, null);

    @Override public int slots() { return 42; }
    @Override public Item item(int slot) { return inventory.getOrDefault(slot, ore); }
    @Override public int count(Item stack) { return stack.count; }
    @Override public boolean isBag(Item stack) { return stack.bag != null; }
    @Override public List<Item> contents(Item stack) { return stack.bag; }
    @Override public Artifacts.Kind artifact(Item stack) { return stack.kind; }
    @Override public GearRarity rarity(Item stack) { return stack.rarity; }

    @ParameterizedTest
    @EnumSource(value = ClickType.class, names = {"PICKUP", "QUICK_MOVE", "SWAP", "CLONE"})
    void scenario34AConflictingExternalTransferIsRejectedBeforeTouchingTheSource(ClickType click) {
        inventory.put(15, new Item(null, null, List.of(feather)));
        var cargo = new ArrayList<>(Collections.nCopies(54, ore));
        cargo.set(53, spare);
        var bag = new Item(null, null, List.copyOf(cargo));
        var chest = new ArrayList<>(List.of(bag));
        for (int button : new int[]{0, 1, 40}) {
            if (ArtifactTransfers.allows(this, chest.getFirst(), false, click, button)) {
                inventory.put(button, chest.removeFirst());
            }
            assertSame(bag, chest.getFirst());
            assertEquals(cargo, bag.bag());
            assertEquals(1, inventory.size());
            assertEquals(0, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 15));
        }
        inventory.clear();
        assertTrue(ArtifactTransfers.allows(this, bag, false, click, 0));
    }

    @Test
    void swapsCanRemoveTheOnlyCopyAndMouseTransfersDoNotDuplicateIt() {
        inventory.put(40, feather);
        assertTrue(ArtifactTransfers.allows(this, spare, false, SWAP, 40));
        assertFalse(ArtifactTransfers.allows(this, spare, false, SWAP, 2));
        for (var type : List.of(PICKUP, QUICK_MOVE, SWAP)) {
            assertTrue(ArtifactTransfers.allows(this, feather, true, type, 0));
        }
        assertFalse(ArtifactTransfers.allows(this, feather, true, CLONE, 2));
        inventory.put(41, inventory.remove(40));
        assertTrue(ArtifactTransfers.allows(this, spare, false, PICKUP, 0));
        assertFalse(ArtifactTransfers.allows(this, spare, false, QUICK_MOVE, 0));
    }

    @Test
    void creativeDragMayFillAChestButCannotCloneIntoTwoPersonalSlotsOrAnOpenBag() {
        inventory.put(41, feather);
        assertTrue(ArtifactTransfers.drag(this, feather, 0));
        assertTrue(ArtifactTransfers.drag(this, feather, 1));
        assertFalse(ArtifactTransfers.drag(this, feather, 2));
        assertTrue(ArtifactTransfers.drag(this, new Item(null, null, List.of(ore)), 3));
    }

    @Test
    void returningAnAllayItemOrSwappingAStandHandKeepsTheBagOnTheEntityOnConflict() {
        inventory.put(40, feather);
        var bag = new Item(null, null, List.of(ore, spare));
        var refusals = new ArrayList<Item>();
        for (int outgoing : new int[]{-1, 0}) {
            assertFalse(ArtifactTransfers.receive(this, bag, outgoing, () -> refusals.add(bag)));
            assertEquals(Map.of(40, feather), inventory);
        }
        assertEquals(List.of(bag, bag), refusals);
        assertTrue(ArtifactTransfers.receive(this, bag, 40, () -> fail()));
    }

    @Test
    void selectingATradeOrSmeltingRecipeChecksAllReturnsBeforeClearingAnyInput() {
        var bag = new Item(null, null, List.of(ore, spare));
        var inputs = new ArrayList<>(List.of(ore, bag));
        var space = new Artifacts.Space<Item>(List.of(), 2, item -> 1, Item::equals);
        inventory.put(40, feather);
        assertEquals(CONFLICT, Siege.returnInputs(this, inputs, space, inputs::clear));
        assertEquals(List.of(ore, bag), inputs);
        inventory.clear();
        inputs.set(0, feather);
        assertEquals(CONFLICT, Siege.returnInputs(this, inputs, space, inputs::clear));
        assertEquals(List.of(feather, bag), inputs);
        inputs.removeFirst();
        assertEquals(MOVED, Siege.returnInputs(this, inputs, space, inputs::clear));
        assertTrue(inputs.isEmpty());
    }

    @Test
    void repeatedShiftCraftingStopsAtTheFirstFeatherAndDoesNotChargeForASecond() {
        var materials = new ArrayList<>(List.of(ore, ore, ore));
        var craft = (java.util.function.Supplier<Item>) () -> {
            materials.removeFirst();
            inventory.put(materials.size(), spare);
            return spare;
        };
        assertSame(spare, ArtifactTransfers.quickMove(this, spare, false, craft, () -> ore));
        assertSame(ore, ArtifactTransfers.quickMove(this, spare, false, craft, () -> ore));
        assertEquals(2, materials.size());
        assertEquals(1, inventory.size());
        assertSame(spare, inventory.values().iterator().next());
    }

    @Test
    void tradeWithTwoNonStackablePaymentsCannotClearJustTheFirst() {
        var bag = new Item(null, null, List.of(ore, spare));
        var payment = new ArrayList<>(List.of(ore, bag));
        var one = new Artifacts.Space<Item>(List.of(), 1, item -> 1, Item::equals);
        var two = new Artifacts.Space<Item>(List.of(), 2, item -> 1, Item::equals);
        assertEquals(NO_SPACE, Siege.returnInputs(this, payment, one, payment::clear));
        assertEquals(List.of(ore, bag), payment);
        assertEquals(MOVED, Siege.returnInputs(this, payment, two, payment::clear));
        assertTrue(payment.isEmpty());
    }

    @Test
    void recipeBookKeepsTheBagInTheGridIfTheLastStoneWouldUseItsSlot() {
        var partial = new Item(null, null, null, 63);
        var bag = new Item(null, null, List.of(spare));
        var pair = new Item(null, null, null, 2);
        var one = new Artifacts.Space<Item>(List.of(partial), 1, item -> isBag(item) ? 1 : 64,
                (left, right) -> !isBag(left) && !isBag(right));
        var two = new Artifacts.Space<>(one.held(), 2, one.capacity(), one.same());
        for (var inputs : List.of(List.of(pair, bag), List.of(ore, ore, bag), List.of(ore, bag, ore))) {
            var grid = new ArrayList<>(inputs);
            assertEquals(NO_SPACE, Siege.returnInputs(this, grid, one, grid::clear));
            assertEquals(inputs, grid);
            assertEquals(MOVED, Siege.returnInputs(this, grid, two, grid::clear));
            assertTrue(grid.isEmpty());
        }
        var grid = new ArrayList<>(List.of(ore, bag));
        assertEquals(MOVED, Siege.returnInputs(this, grid, one, grid::clear));
        assertTrue(grid.isEmpty());
    }

    @Test
    void prefilledBagsCannotBypassTheLimitWithASecondBagInside() {
        var hidden = new Item(null, null, List.of(ore, spare));
        var outer = new Item(null, null, List.of(hidden));
        inventory.put(40, feather);
        assertFalse(Siege.canCarry(this, outer, -1));
        assertEquals(Map.of(40, feather), inventory);
        assertEquals(List.of(ore, spare), hidden.bag());
        inventory.clear();
        assertFalse(Siege.canCarry(this, outer, -1));
        assertTrue(Siege.canCarry(this, hidden, -1));
    }
}
