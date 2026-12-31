package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class JetpackFlightTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final Participant player = new Participant(new UUID(47, 1), Siege.Dimension.MINING, true, false, notice -> {});
    private final JetpackFlight flight = new JetpackFlight();

    @Test
    void repeatedJumpMessagesCannotChangeTheStepOrSpendFasterThanTheServerClock() {
        var pack = new Jetpack(GearRarity.LEGENDARY, 0);
        double y = -41;
        for (int tick = 0; tick < 160; tick++) {
            for (int i = 0; i < 10; i++) flight.input(true);
            var step = flight.step(siege, player, pack, true).orElseThrow();
            pack = step.pack();
            assertEquals(tick + 1, pack.spent());
            y += step.rise();
            assertEquals(y, flight.vertical(y, 1000));
            assertEquals(y, flight.vertical(y, -200));
            assertTrue(flight.lifting());
        }
        assertEquals(23, y, 1e-9);
        flight.input(true);
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        assertFalse(flight.lifting());
        assertEquals(y - .08, flight.vertical(y, y - .08));
    }

    @Test
    void horizontalSpeedSurvivesActivationAndGravityResumesOnRelease() {
        var pack = new Jetpack(GearRarity.UNCOMMON, 0);
        flight.input(true);
        assertEquals(.25, flight.step(siege, player, pack, true).orElseThrow().rise());
        assertEquals(new Vec3(.22, 0, -.18), JetpackFlight.horizontal(new Vec3(.22, -.8, -.18)));
        flight.input(false);
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        assertEquals(18.9, flight.vertical(19, 18.9));
        assertFalse(flight.lifting());
    }

    @Test
    void staleInputDoesNotCarryOverToTheNextPackOrAnotherPlayer() {
        var pack = new Jetpack(GearRarity.RARE, 60);
        flight.input(true);
        var used = flight.step(siege, player, pack, true).orElseThrow().pack();
        assertTrue(new JetpackFlight().step(siege, player, pack, true).isEmpty());
        assertTrue(flight.step(siege, player, null, true).isEmpty());
        assertFalse(flight.lifting());
        assertTrue(flight.step(siege, player, used, true).isEmpty());
        flight.input(true);
        assertTrue(flight.step(siege, player, used, false).isEmpty());
        assertTrue(flight.step(siege, player, used, true).isEmpty());
    }

    @Test
    void aSilentConnectionCannotKeepAnEngineRunning() {
        var pack = new Jetpack(GearRarity.EPIC, 0);
        flight.input(true);
        for (int i = 0; i < 4; i++) {
            pack = flight.step(siege, player, pack, true).orElseThrow().pack();
        }
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        assertFalse(flight.lifting());
        assertEquals(136, pack.remaining());
    }

    @Test
    void shortBurstsBeforeTheHeightReceiptAreNotLost() {
        for (int receipt : new int[]{2, 3, 5}) {
            var engine = new JetpackFlight();
            var pack = new Jetpack(GearRarity.COMMON, 0);
            var held = new boolean[]{true, false, true, true, false, false};
            Vec3 pending = null;
            double y = 40;
            for (int i = 0; i < held.length; i++) {
                if (i == receipt && pending != null) {
                    y = pending.y;
                    pending = null;
                }
                boolean lifting = engine.lifting();
                engine.input(held[i] && !engine.transferring(pending));
                var step = engine.step(siege, player, pack, true);
                if (step.isPresent()) {
                    pack = step.get().pack();
                    y += step.get().rise();
                    pending = engine.pendingPosition(pending, y);
                } else if (lifting) {
                    engine.confirmHeight(engine::cancel);
                    pending = new Vec3(8, y, -12);
                }
            }
            assertEquals(3, pack.spent(), "receipt tick " + receipt);
            assertEquals(40.6, y, 1e-9, "receipt tick " + receipt);
        }
    }

    @Test
    void anActualPortalCancelsTheBurstEvenAfterAHeightCorrection() {
        var pending = new Vec3(20, 64, 0);
        flight.confirmHeight(flight::cancel);
        flight.input(true);
        flight.cancel();
        assertTrue(flight.transferring(pending));
        assertSame(pending, flight.pendingPosition(pending, 10));
        assertTrue(flight.step(siege, player, new Jetpack(GearRarity.COMMON, 1), true).isEmpty());
        assertFalse(flight.transferring(null));
    }
}
