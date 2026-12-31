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

import static net.minecraft.world.inventory.ClickType.*;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactTransfersTest implements Artifacts.Inventory<ArtifactTransfersTest.Item> {
    record Item(Artifacts.Kind kind, GearRarity rarity, List<Item> bag) {}
    private final Map<Integer, Item> inventory = new HashMap<>();
    private final Item feather = new Item(Artifacts.Kind.FEATHER, GearRarity.LEGENDARY, null);
    private final Item spare = new Item(Artifacts.Kind.FEATHER, GearRarity.COMMON, null);
    private final Item ore = new Item(null, null, null);

    @Override public int slots() { return 42; }
    @Override public Item item(int slot) { return inventory.getOrDefault(slot, ore); }
    @Override public int count(Item stack) { return 1; }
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
        assertFalse(ArtifactTransfers.allows(this, feather, true, QUICK_CRAFT, 8));
        assertTrue(ArtifactTransfers.allows(this, feather, true, QUICK_CRAFT, 0));
    }

    @Test
    void repeatedShiftCraftingStopsAtTheFirstFeatherAndDoesNotChargeForASecond() {
        int materials = 3;
        while (materials > 0 && ArtifactTransfers.allows(this, spare, false, QUICK_MOVE, 0)) {
            inventory.put(materials--, spare);
        }
        assertEquals(2, materials);
        assertEquals(1, inventory.size());
        assertEquals(8, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 10));
    }
}
