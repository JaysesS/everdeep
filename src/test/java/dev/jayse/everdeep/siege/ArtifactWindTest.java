package dev.jayse.everdeep.siege;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestBags.*;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactWindTest {
    private final Player owner = new Player();

    private Stack ring(GearRarity rarity) {
        var item = new Stack("wind_ring");
        item.rarity = rarity;
        return item;
    }

    @ParameterizedTest
    @CsvSource({"COMMON,8", "UNCOMMON,12", "RARE,18", "EPIC,25", "LEGENDARY,35"})
    void firstModelBonusByRarity(GearRarity rarity, int bonus) {
        var ring = ring(rarity);
        owner.inventory.put(0, ring);
        assertEquals(bonus, Siege.artifacts(owner).windPercent(true, false));
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void walkingAndSprintingKeepOneBonusAcrossMovesAndLoseItOnRemoval(GearRarity rarity) {
        var ring = ring(rarity);
        checkSpeed(0);
        owner.inventory.put(27, ring);
        int bonus = Siege.artifacts(owner).windPercent(true, false);
        assertTrue(bonus > 0);
        checkSpeed(bonus);
        assertFalse(Siege.canCarry(owner, new Stack("wind_ring"), -1));
        for (var kind : Bag.Kind.values()) {
            owner.inventory.put(40, new Stack(kind.path()));
            owner.open(40);
            owner.inventory.remove(27);
            owner.put(8, ring, Bag.Cargo.ARTIFACT);
            checkSpeed(bonus);
            owner.open(40);
            checkSpeed(bonus);
            owner.put(8, EMPTY);
            checkSpeed(0);
            owner.inventory.put(27, ring);
        }
        owner.inventory.remove(27);
        checkSpeed(0);
    }

    private void checkSpeed(int expected) {
        var effects = Siege.artifacts(owner);
        assertEquals(expected, effects.windPercent(true, false));
        assertEquals(0, effects.windPercent(false, false));
        assertEquals(0, effects.windPercent(true, true), "Jetpack thrust suppresses the walking bonus");
        assertEquals(expected, effects.windPercent(true, false), "An ordinary jump keeps the walking bonus");
        assertEquals(0, Siege.artifacts(new Player()).windPercent(true, false));
        for (var source : Artifacts.Harm.values()) assertEquals(10, effects.damage(source, 10));
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void transferringTheSameRingDoesNotStackANewBonus(GearRarity rarity) {
        var ring = ring(rarity);
        owner.inventory.put(0, ring);
        int worn = Siege.artifacts(owner).windPercent(true, false);
        assertTrue(worn > 0);
        owner.inventory.put(41, ring);
        checkSpeed(worn);
        owner.inventory.remove(0);
        checkSpeed(worn);
        owner.inventory.remove(41);
        checkSpeed(0);
    }
}
