package dev.jayse.everdeep.siege;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Artifacts.Harm.*;
import static dev.jayse.everdeep.siege.TestBags.*;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactTest {
    private final Player player = new Player();

    @ParameterizedTest
    @EnumSource(Bag.Kind.class)
    void aFeatherBeyondTheLastAccessibleSlotDoesNotGiveProtectionOrPassAdmission(Bag.Kind kind) {
        var feather = new Stack("feather");
        feather.rarity = GearRarity.LEGENDARY;
        var bag = new Stack(kind.path());
        int size = new Bag(kind, GearRarity.COMMON).slots();
        for (int i = 0; i < size; i++) bag.contents.add(EMPTY);
        bag.contents.add(feather);
        assertFalse(Siege.canCarry(player, bag, -1));
        player.inventory.put(0, bag);
        assertTrue(Siege.openBag(player, 0).isEmpty());
        assertEquals(10, Siege.artifacts(player).damage(FALL, 10));
        assertFalse(Siege.canCarry(player, new Stack("feather"), -1));
        assertTrue(Siege.canCarry(player, new Stack("iron"), -1));
        assertTrue(Siege.canCarry(player, new Stack("feather"), 0));
        assertSame(feather, bag.contents.get(size));
        player.inventory.clear();
        bag.rarity = GearRarity.UNCOMMON;
        assertTrue(Siege.canCarry(player, bag, -1));
        player.inventory.put(0, bag);
        player.open(0);
        assertSame(feather, player.slots.get(size));
        assertEquals(0, Siege.artifacts(player).damage(FALL, 10));
    }

    @ParameterizedTest
    @EnumSource(Artifacts.Kind.class)
    void scenario34ASecondCopyCannotEnterEvenInsideAFullBackpack(Artifacts.Kind kind) {
        var first = new Stack(kind.path());
        first.rarity = GearRarity.LEGENDARY;
        var other = new Stack(kind.path());
        var backpack = new Stack("backpack");
        for (int i = 0; i < 17; i++) backpack.contents.add(new Stack("iron", 64));
        backpack.contents.add(other);
        var contents = List.copyOf(backpack.contents);
        player.inventory.put(0, new Stack("miners_bag"));
        player.open(0);
        player.put(8, first, Bag.Cargo.ARTIFACT);
        assertFalse(Siege.canCarry(player, other, -1));
        assertFalse(Siege.canCarry(player, backpack, 40));
        assertTrue(Siege.canCarry(player, backpack, 0), "Exchanging the complete bag removes the first copy");
        assertEquals(contents, backpack.contents);
        assertSame(first, player.item(0).contents.get(8));
        assertSame(EMPTY, player.item(40));
        player.put(8, EMPTY);
        assertTrue(Siege.canCarry(player, backpack, 40));
        player.inventory.put(40, backpack);
        assertFalse(Siege.canCarry(player, other, -1));
    }

    @Test
    void twoCopiesOnTheSourceSideNeverEnterTogetherAndCursorReservesAFeatherDuringTransfer() {
        var bag = new Stack("backpack");
        bag.contents.add(new Stack("feather"));
        bag.contents.add(new Stack("feather"));
        assertFalse(Siege.canCarry(player, bag, -1));
        assertFalse(Siege.canCarry(player, new Stack("feather", 2), -1));
        bag.contents.removeLast();
        player.inventory.put(41, new Stack("feather"));
        assertFalse(Siege.canCarry(player, bag, -1));
        assertTrue(Siege.canCarry(player, bag, 41));
        assertTrue(Siege.canCarry(player, new Stack("iron", 64), -1));
    }

    @Test
    void scenario34LegendaryFeatherPreventsEvenALethalFallInEveryPosition() {
        var feather = new Stack("feather");
        feather.rarity = GearRarity.LEGENDARY;
        for (int slot : new int[]{0, 40, 35, 41}) {
            player.inventory.put(slot, feather);
            assertEquals(0, Siege.artifacts(player).damage(FALL, 100));
            assertEquals(100, Siege.artifacts(player).damage(OTHER, 100));
            player.inventory.remove(slot);
        }
        for (var kind : Bag.Kind.values()) {
            player.inventory.put(40, new Stack(kind.path()));
            player.open(40);
            player.put(0, feather, Bag.Cargo.ARTIFACT);
            assertEquals(0, Siege.artifacts(player).damage(FALL, 100));
            player.put(0, EMPTY);
            assertEquals(100, Siege.artifacts(player).damage(FALL, 100));
        }
    }

    @ParameterizedTest
    @CsvSource({"COMMON,8", "UNCOMMON,6", "RARE,4", "EPIC,2", "LEGENDARY,0"})
    void firstModelDamageWhileMovingBetweenHandsPocketsAndBothBags(
            GearRarity rarity, float loss) {
        var feather = new Stack("feather");
        feather.rarity = rarity;
        assertEquals(10, Siege.artifacts(player).damage(FALL, 10));
        for (int slot : new int[]{0, 40, 35, 41}) {
            player.inventory.put(slot, feather);
            assertEquals(20 - loss, 20 - Siege.artifacts(player).damage(FALL, 10));
            assertEquals(10, Siege.artifacts(player).damage(OTHER, 10));
            player.inventory.remove(slot);
        }
        for (var kind : Bag.Kind.values()) {
            player.inventory.put(40, new Stack(kind.path()));
            player.open(40);
            int last = player.slots.size() - 1;
            player.put(last, feather, Bag.Cargo.ARTIFACT);
            assertEquals(20 - loss, 20 - Siege.artifacts(player).damage(FALL, 10));
            player.open(40);
            assertEquals(loss / 4, Siege.artifacts(player).damage(FALL, 2.5f));
            player.put(last, EMPTY);
            assertEquals(10, Siege.artifacts(player).damage(FALL, 10));
        }
    }
}
