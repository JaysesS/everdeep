package dev.jayse.everdeep.siege;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Artifacts.Harm.*;
import static dev.jayse.everdeep.siege.TestBags.*;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactWardsTest {
    private final Player player = new Player();

    @ParameterizedTest
    @CsvSource({"COMMON,8.5", "UNCOMMON,7.5", "RARE,6", "EPIC,4.5", "LEGENDARY,2.5"})
    void scenario33FirstModelEachWardOnlyReducesItsOwnRemainingDamage(GearRarity rarity, float loss) {
        var fire = new Stack("fire_ward");
        var archer = new Stack("archer_ward");
        fire.rarity = archer.rarity = rarity;
        checkLoss(10, 10);
        player.inventory.put(40, archer);
        checkLoss(loss, 10);
        player.inventory.remove(40);
        player.inventory.put(4, new Stack("miners_bag"));
        player.open(4);
        player.put(8, fire, Bag.Cargo.ARTIFACT);
        checkLoss(10, loss);
        player.inventory.put(0, new Stack("backpack"));
        player.open(0);
        player.put(17, archer, Bag.Cargo.ARTIFACT);
        checkLoss(loss, loss);
        player.put(17, EMPTY);
        player.inventory.put(34, archer);
        checkLoss(loss, loss);
        assertEquals(10, Siege.artifacts(new Player()).damage(ARROW, 10));
    }

    private void checkLoss(float arrow, float heat) {
        var worn = Siege.artifacts(player);
        assertEquals(arrow, worn.damage(ARROW, 10), 1e-6);
        assertEquals(heat, worn.damage(FIRE, 10), 1e-6);
        assertEquals(heat / 4, worn.damage(LAVA, 2.5f), 1e-6);
        assertEquals(10, worn.damage(FALL, 10));
        assertEquals(10, worn.damage(OTHER, 10));
        assertEquals(0, worn.damage(FIRE, 0));
    }

    @Test
    void scenario33ABurningArrowAndItsLaterBurnAreSeparateHitsAndFeatherKeepsWorking() {
        var fire = new Stack("fire_ward");
        var feather = new Stack("feather");
        feather.rarity = fire.rarity = GearRarity.LEGENDARY;
        player.inventory.put(0, feather);
        player.inventory.put(40, new Stack("archer_ward"));
        var pack = new Stack("backpack");
        pack.contents.add(fire);
        assertTrue(Siege.canCarry(player, pack, -1));
        player.inventory.put(12, pack);
        var worn = Siege.artifacts(player);
        float health = 20 - worn.damage(ARROW, 10) - worn.damage(FIRE, 2) - worn.damage(FALL, 6);
        assertEquals(11, health, 1e-6);
        assertFalse(Siege.canCarry(player, fire, -1));
    }
}
