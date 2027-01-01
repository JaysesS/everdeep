package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.EnumMap;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static net.minecraft.world.InteractionHand.*;
import static org.junit.jupiter.api.Assertions.*;

class TurretLoadingTest {
    @Test
    void oneClickUsesOneHandAndTheSecondPlayerOnlyFillsTheRemainingSpace() {
        var core = new Cell(20, 70, 0);
        var turret = new Cell(24, 70, 0);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)));
        var one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
        assertTrue(siege.installTurret(one, turret, GearRarity.RARE, 0, () -> true));
        var held = new EnumMap<InteractionHand, Integer>(InteractionHand.class);
        held.put(MAIN_HAND, 59);
        held.put(OFF_HAND, 20);
        assertTrue(TurretBlock.load(siege, turret, one, MAIN_HAND, held::get, (hand, n) -> held.merge(hand, -n, Integer::sum)));
        assertEquals(0, held.get(MAIN_HAND));
        assertEquals(20, held.get(OFF_HAND));
        assertFalse(TurretBlock.load(siege, turret, one, OFF_HAND, held::get, (hand, n) -> fail()));
        assertEquals(59, siege.turretAt(turret).orElseThrow().arrows());
        assertTrue(TurretBlock.load(siege, turret, two, MAIN_HAND, held::get, (hand, n) -> held.merge(hand, -n, Integer::sum)));
        assertEquals(15, held.get(OFF_HAND));
        assertFalse(TurretBlock.load(siege, turret, one, MAIN_HAND, held::get, (hand, n) -> fail()));
        assertEquals(64, siege.turretAt(turret).orElseThrow().arrows());
    }
}
