package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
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
            assertEquals(y, reported(y, 1000));
            assertEquals(y, reported(y, -200));
            assertTrue(flight.lifting());
        }
        assertEquals(23, y, 1e-9);
        flight.input(true);
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        assertFalse(flight.lifting());
        assertEquals(y - .08, reported(y, y - .08));
    }

    @Test
    void horizontalSpeedSurvivesActivationAndGravityResumesOnRelease() {
        var pack = new Jetpack(GearRarity.UNCOMMON, 0);
        flight.input(true);
        assertEquals(.25, flight.step(siege, player, pack, true).orElseThrow().rise());
        assertEquals(new Vec3(.22, 0, -.18), JetpackFlight.horizontal(new Vec3(.22, -.8, -.18)));
        flight.input(false);
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        assertEquals(18.9, reported(19, 18.9));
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

    private double reported(double actual, double client) {
        return flight.movement(new ServerboundMovePlayerPacket.Pos(0, client, 0, false), actual).getY(actual);
    }

    @Test
    void shortBurstsBeforeTheHeightReceiptAreNotLost() {
        for (int delay : new int[]{2, 3, 5}) {
            var engine = new JetpackFlight();
            var pack = new Jetpack(GearRarity.COMMON, 0);
            var held = new boolean[]{true, false, true, true, false, false};
            var replies = new HashMap<Integer, JetpackPackets.Receipt>();
            double y = 40;
            for (int tick = 0; tick < held.length; tick++) {
                if (replies.containsKey(tick)) engine.received(replies.get(tick));
                engine.input(held[tick]);
                var step = engine.step(siege, player, pack, true);
                if (step.isPresent()) {
                    pack = step.get().pack();
                    y += step.get().rise();
                    replies.put(tick + delay, engine.height(y).receipt());
                }
            }
            assertEquals(3, pack.spent(), "delay " + delay);
            assertEquals(40.6, y, 1e-9, "delay " + delay);
        }
    }

    @Test
    void sixtyBurstsWithThreeTicksRoundTripKeepHorizontalMovementAndRotation() {
        var replies = new HashMap<Integer, JetpackPackets.Receipt>();
        var pack = new Jetpack(GearRarity.COMMON, 0);
        double y = 40;
        for (int tick = 0; tick < 120; tick++) {
            if (replies.containsKey(tick)) flight.received(replies.get(tick));
            flight.input(tick % 2 == 0);
            var step = flight.step(siege, player, pack, true);
            if (step.isPresent()) {
                pack = step.get().pack();
                y += step.get().rise();
                var height = flight.height(y);
                assertEquals(y, height.y());
                replies.put(tick + 3, height.receipt());
            }
            double x = .12 * (tick + 1);
            var incoming = new ServerboundMovePlayerPacket.PosRot(x, y - .4, -x, 30, -15, true);
            var movement = flight.movement(incoming, y);
            assertEquals(x, movement.getX(0));
            assertEquals(-x, movement.getZ(0));
            assertEquals(30, movement.getYRot(0));
            assertEquals(-15, movement.getXRot(0));
            assertEquals(y, movement.getY(0));
            assertFalse(movement.isOnGround());
        }
        assertEquals(60, pack.spent());
        assertEquals(52, y, 1e-9);
        flight.received(replies.get(121));
        assertEquals(51.92, reported(y, 51.92));
    }

    @Test
    void realTeleportCancelsInputAndOldOrRepeatedReceiptsCannotReleaseANewerHeight() {
        var pack = new Jetpack(GearRarity.COMMON, 1);
        flight.input(true);
        assertTrue(flight.step(siege, player, pack, true).isPresent());
        var old = flight.height(65).receipt();
        flight.cancel();
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        assertEquals(80, reported(81, 80));
        flight.input(true);
        assertTrue(flight.step(siege, player, pack, true).isPresent());
        var latest = flight.height(82).receipt();
        flight.input(false);
        assertTrue(flight.step(siege, player, pack, true).isEmpty());
        flight.received(old);
        flight.received(old);
        assertEquals(82, reported(82, 65));
        flight.received(latest);
        flight.received(latest);
        assertEquals(81.95, reported(82, 81.95));
    }

    @Test
    void rotationAndGroundOnlyPacketsPreserveTheirFieldsDuringAndAfterThrust() {
        var look = new ServerboundMovePlayerPacket.Rot(-45, 28, true);
        var ground = new ServerboundMovePlayerPacket.StatusOnly(true);
        var position = new ServerboundMovePlayerPacket.Pos(.2, 22, .1, true);
        var pending = flight.height(65);
        for (var packet : new ServerboundMovePlayerPacket[]{look, ground, position}) {
            var move = flight.movement(packet, 65);
            assertFalse(move.isOnGround());
            assertEquals(packet.hasRotation(), move.hasRotation());
            assertEquals(packet.hasPosition(), move.hasPosition());
            assertEquals(packet.getYRot(0), move.getYRot(0));
            assertEquals(packet.getXRot(0), move.getXRot(0));
            assertEquals(packet.getX(0), move.getX(0));
            assertEquals(packet.getZ(0), move.getZ(0));
            assertEquals(65, move.getY(65));
        }
        flight.received(pending.receipt());
        assertSame(ground, flight.movement(ground, 65));
        assertSame(look, flight.movement(look, 65));
        assertSame(position, flight.movement(position, 65));
    }
}
