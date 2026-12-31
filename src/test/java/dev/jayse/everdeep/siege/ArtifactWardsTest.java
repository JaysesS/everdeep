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
        var ally = Siege.artifacts(new Player());
        for (var source : Artifacts.Harm.values()) assertEquals(10, ally.damage(source, 10));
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
        player.inventory.put(40, new Stack("archer_ward"));
        float arrowLoss = Siege.artifacts(player).damage(ARROW, 10);
        assertTrue(arrowLoss > 0 && arrowLoss < 10);
        var archer = player.inventory.remove(40);
        var pack = new Stack("backpack");
        pack.contents.add(fire);
        player.inventory.put(12, pack);
        float burnLoss = Siege.artifacts(player).damage(FIRE, 2);
        assertTrue(burnLoss > 0 && burnLoss < 2);
        player.inventory.remove(12);
        player.inventory.put(0, feather);
        player.inventory.put(40, archer);
        assertTrue(Siege.canCarry(player, pack, -1));
        player.inventory.put(12, pack);
        var worn = Siege.artifacts(player);
        assertEquals(arrowLoss, worn.damage(ARROW, 10));
        assertEquals(burnLoss, worn.damage(FIRE, 2));
        assertEquals(0, worn.damage(FALL, 6));
        assertFalse(Siege.canCarry(player, fire, -1));
    }
}
