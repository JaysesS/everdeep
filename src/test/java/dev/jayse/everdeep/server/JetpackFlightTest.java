package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class JetpackFlightTest {
    private static final class Pack {
        Jetpack value = new Jetpack(GearRarity.COMMON, 0);
    }

    private static final class Pilot implements JetpackFlight.Pilot<Pack> {
        final SiegeData data = new SiegeData(ZOMBIES);
        final Participant player = new Participant(new UUID(47, 1), Siege.Dimension.MINING, true, false, notice -> {});
        final List<JetpackPackets.Height> messages = new ArrayList<>();
        Pack chest = new Pack();
        boolean airborne = true;
        boolean supported;
        boolean transferring;
        boolean available = true;
        double ceiling = 320;
        double y = 40;

        @Override public Pack equipped() { return chest; }
        @Override public boolean available() { return available; }
        @Override public boolean supported() { return supported; }
        @Override public boolean inPortal() { return transferring; }
        @Override public boolean airborne() { return airborne; }
        @Override public SiegeData data() { return data; }
        @Override public Participant member() { return player; }
        @Override public Jetpack read(Pack pack) { return pack.value; }
        @Override public void save(Pack pack, Jetpack state) { pack.value = state; }
        @Override public double rise(double step) {
            y = Math.min(ceiling, y + step);
            return y;
        }
        @Override public void send(JetpackPackets.Height height) { messages.add(height); }
    }

    private final JetpackFlight<Pack> flight = new JetpackFlight<>();
    private final Pilot pilot = new Pilot();

    private void tick(boolean held) {
        flight.input(pilot, held);
        flight.tick(pilot, false);
    }

    private double reported(double client) {
        return flight.movement(new ServerboundMovePlayerPacket.Pos(0, client, 0, false), pilot.y).getY(pilot.y);
    }

    @Test
    void repeatedJumpMessagesCannotChangeTheStepOrSpendFasterThanTheServerClock() {
        pilot.chest.value = new Jetpack(GearRarity.LEGENDARY, 0);
        for (int tick = 0; tick < 160; tick++) {
            for (int i = 0; i < 10; i++) flight.input(pilot, true);
            flight.tick(pilot, false);
            assertEquals(tick + 1, pilot.chest.value.spent());
            assertEquals(pilot.y, reported(1000));
            assertEquals(pilot.y, reported(-200));
            assertEquals(pilot.y, pilot.messages.getLast().y());
            assertTrue(flight.lifting());
            flight.received(pilot.messages.getLast().receipt());
        }
        assertEquals(104, pilot.y, 1e-9);
        tick(true);
        assertFalse(flight.lifting());
        assertEquals(160, pilot.messages.size());
        assertEquals(pilot.y - .08, reported(pilot.y - .08));
    }

    @Test
    void switchingPacksBetweenInputAndTickAndBetweenTicksCannotSpendEitherByMistake() {
        var first = pilot.chest;
        flight.input(pilot, true);
        var second = pilot.chest = new Pack();
        flight.tick(pilot, false);
        assertEquals(0, first.value.spent());
        assertEquals(0, second.value.spent());
        assertTrue(pilot.messages.isEmpty());
        tick(true);
        assertEquals(1, second.value.spent());
        pilot.chest = first;
        flight.tick(pilot, false);
        pilot.chest = second;
        flight.tick(pilot, false);
        assertEquals(0, first.value.spent());
        assertEquals(1, second.value.spent());
        assertEquals(1, pilot.messages.size());
        pilot.chest = null;
        tick(true);
        assertFalse(flight.lifting());
        assertEquals(1, pilot.messages.size());
    }

    @Test
    void noChargeOnTheGroundAndNoStaleInputAfterLanding() {
        pilot.airborne = false;
        tick(true);
        pilot.airborne = true;
        flight.tick(pilot, false);
        assertEquals(0, pilot.chest.value.spent());
        assertFalse(flight.lifting());
    }

    @Test
    void aSilentConnectionStopsAfterFourStepsAndReleasesUnacknowledgedAltitudeAfterTwentyTicks() {
        pilot.ceiling = 40.1;
        tick(true);
        for (int i = 0; i < 3; i++) flight.tick(pilot, false);
        assertEquals(40.1, pilot.y);
        assertEquals(4, pilot.chest.value.spent());
        for (int tick = 1; tick < 20; tick++) {
            flight.tick(pilot, false);
            assertFalse(flight.lifting());
            assertEquals(40.1, reported(39));
        }
        flight.tick(pilot, false);
        assertEquals(39, reported(39));
        assertEquals(4, pilot.messages.size());
        assertEquals(4, pilot.chest.value.spent());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 5})
    void shortBurstsBeforeTheHeightReceiptAreNotLost(int delay) {
        var held = new boolean[]{true, false, true, true, false, false};
        var replies = new HashMap<Integer, JetpackPackets.Receipt>();
        for (int t = 0; t < held.length; t++) {
            if (replies.containsKey(t)) flight.received(replies.get(t));
            tick(held[t]);
            if (held[t]) replies.put(t + delay, pilot.messages.getLast().receipt());
        }
        assertEquals(3, pilot.chest.value.spent());
        assertEquals(3, pilot.messages.size());
        assertEquals(40.6, pilot.y, 1e-9);
    }

    @Test
    void sixtyBurstsWithThreeTicksRoundTripKeepHorizontalMovementAndRotation() {
        var replies = new HashMap<Integer, JetpackPackets.Receipt>();
        for (int t = 0; t < 120; t++) {
            if (replies.containsKey(t)) flight.received(replies.get(t));
            tick(t % 2 == 0);
            if (t % 2 == 0) replies.put(t + 3, pilot.messages.getLast().receipt());
            double x = .12 * (t + 1);
            var incoming = new ServerboundMovePlayerPacket.PosRot(x, pilot.y - .4, -x, 30, -15, true);
            var movement = flight.movement(incoming, pilot.y);
            assertEquals(x, movement.getX(0));
            assertEquals(-x, movement.getZ(0));
            assertEquals(30, movement.getYRot(0));
            assertEquals(-15, movement.getXRot(0));
            assertEquals(pilot.y, movement.getY(0));
            assertFalse(movement.isOnGround());
        }
        assertEquals(60, pilot.chest.value.spent());
        assertEquals(52, pilot.y, 1e-9);
        flight.received(replies.get(121));
        assertEquals(51.92, reported(51.92));
    }

    @Test
    void teleportCancelsInputAndOldOrRepeatedReceiptsCannotReleaseANewerHeight() {
        tick(true);
        var old = pilot.messages.getLast().receipt();
        flight.cancel();
        flight.tick(pilot, true);
        pilot.y = 81;
        flight.tick(pilot, false);
        assertFalse(flight.lifting());
        assertEquals(80, reported(80));
        tick(true);
        var latest = pilot.messages.getLast().receipt();
        tick(false);
        flight.received(old);
        flight.received(old);
        assertEquals(81.2, reported(65));
        flight.received(latest);
        flight.received(latest);
        assertEquals(81.15, reported(81.15));
    }

    @Test
    void rotationAndGroundOnlyPacketsPreserveTheirFieldsDuringAndAfterThrust() {
        var look = new ServerboundMovePlayerPacket.Rot(-45, 28, true);
        var ground = new ServerboundMovePlayerPacket.StatusOnly(true);
        var position = new ServerboundMovePlayerPacket.Pos(.2, 22, .1, true);
        tick(true);
        tick(false);
        assertEquals(new Vec3(.22, 0, -.18), JetpackPilot.horizontal(new Vec3(.22, -.8, -.18)));
        for (var packet : new ServerboundMovePlayerPacket[]{look, ground, position}) {
            var move = flight.movement(packet, pilot.y);
            assertFalse(move.isOnGround());
            assertEquals(packet.hasRotation(), move.hasRotation());
            assertEquals(packet.hasPosition(), move.hasPosition());
            assertEquals(packet.getYRot(0), move.getYRot(0));
            assertEquals(packet.getXRot(0), move.getXRot(0));
            assertEquals(packet.getX(0), move.getX(0));
            assertEquals(packet.getZ(0), move.getZ(0));
            assertEquals(pilot.y, move.getY(pilot.y));
        }
        flight.received(pilot.messages.getLast().receipt());
        assertSame(ground, flight.movement(ground, pilot.y));
        assertSame(look, flight.movement(look, pilot.y));
        assertSame(position, flight.movement(position, pilot.y));
    }

    @Test
    void scenario47OnlyTheWornPackRechargesWhenStandingOnSupportOutsideATransfer() {
        var worn = pilot.chest;
        worn.value = new Jetpack(GearRarity.COMMON, 79);
        tick(true);
        assertEquals(0, worn.value.remaining());
        flight.received(pilot.messages.getLast().receipt());
        tick(true);
        assertFalse(flight.lifting());
        pilot.airborne = false;
        flight.tick(pilot, false); // No block touching the feet.
        pilot.supported = true;
        flight.tick(pilot, true); // Awaiting teleport confirmation.
        pilot.transferring = true;
        flight.tick(pilot, false);
        pilot.transferring = false;
        pilot.available = false;
        flight.tick(pilot, false);
        pilot.available = true;
        assertEquals(new Jetpack(GearRarity.COMMON, 80), worn.value);

        flight.tick(pilot, false);
        pilot.chest = null;
        flight.tick(pilot, false);
        var spare = pilot.chest = new Pack();
        spare.value = new Jetpack(GearRarity.COMMON, 80);
        flight.tick(pilot, false);
        assertEquals(0, worn.value.remaining());
        assertEquals(0, spare.value.remaining());

        pilot.chest = worn;
        var rejoined = new JetpackFlight<Pack>();
        rejoined.tick(pilot, false);
        assertEquals(1, worn.value.remaining());
        assertEquals(0, spare.value.remaining());
        assertEquals(1, pilot.messages.size());
        pilot.airborne = true;
        pilot.supported = false;
        rejoined.input(pilot, true);
        rejoined.tick(pilot, false);
        assertEquals(0, worn.value.remaining());
        assertEquals(2, pilot.messages.size());
        assertEquals(40.4, pilot.messages.getLast().y(), 1e-9);
    }
}
