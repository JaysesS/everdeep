package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.JetpackItem;
import dev.jayse.everdeep.gear.JetpackStack;
import dev.jayse.everdeep.network.JetpackPackets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class JetpackJourneyTest implements Expeditions.Travel, JetpackFlight.Pilot<JetpackStack> {
    private final UUID id = new UUID(47, 1);
    private final Cell entrance = new Cell(-30, 70, 100);
    private final Cell exit = new Cell(0, 79, 0);
    private final SiegeData data = new SiegeData(ZOMBIES);
    private ReturnPoint position = new ReturnPoint(OVERWORLD, entrance);
    private boolean loaded;
    private boolean standing = true;
    private JetpackStack chest = new JetpackStack();
    private JetpackFlight<JetpackStack> flight = new JetpackFlight<>();

    @Override public Cell preparePlatform() { return exit; }
    @Override public MiningPortals.Site portals() { return MiningRecoveryTest.readyPlatform(exit).site(); }
    @Override public ReturnPoint.Surface surfaceExit(Cell gate) { return fail(); }
    @Override public ReturnPoint.Landing inspect(ReturnPoint point) {
        return new ReturnPoint.Landing(true, 0, loaded, point.feet().equals(exit));
    }

    @Override public boolean move(ReturnPoint target) {
        flight.cancel();
        position = target;
        return true;
    }

    @Override public SiegeData data() { return data; }
    @Override public Participant member() { return new Participant(id, position.dimension(), true, false, n -> {}); }
    @Override public boolean available() { return true; }
    @Override public boolean airborne() { return !standing; }
    @Override public boolean supported() { return standing; }
    @Override public boolean inPortal() { return false; }
    @Override public JetpackStack equipped() { return chest; }
    @Override public Jetpack read(JetpackStack pack) { return pack.charge(); }
    @Override public void save(JetpackStack pack, Jetpack state) { JetpackItem.save(pack, state); }
    @Override public double rise(double step) { return position.feet().y() + step; }
    @Override public void send(JetpackPackets.Height height) { flight.received(height.receipt()); }

    private void cross(Cell gate, Expeditions.Result expected) {
        standing = true;
        var before = equipped().charge();
        var siege = data.siege();
        loaded = false;
        data.gateRequests.put(id, new MiningGate.Request(null, null, SiegeData.pos(gate), siege.expeditions(), null));
        assertEquals(Expeditions.Result.LOADING, siege.useGate(id, member().dimension(), gate, this));
        for (int i = 0; i < 5; i++) flight.tick(this, false);
        assertEquals(before, equipped().charge());
        loaded = true;
        assertEquals(expected, siege.useGate(id, member().dimension(), gate, this));
        data.gateRequests.remove(id);
        flight.tick(this, true);
        assertEquals(before, equipped().charge());
    }

    @Test
    void scenario47ASecondTripWithAPartiallyUsedPackDoesNotRefreshItsCharge() {
        cross(entrance, Expeditions.Result.ENTERED);
        assertEquals(MINING, member().dimension());
        standing = false;
        for (int i = 0; i < 77; i++) {
            flight.input(this, true);
            flight.tick(this, false);
        }
        flight.input(this, false);
        flight.tick(this, false);
        assertEquals(3, equipped().charge().remaining());
        cross(exit, Expeditions.Result.RETURNED);
        assertEquals(OVERWORLD, member().dimension());
        assertEquals(Component.translatable("everdeep.jetpack.time", "0.15"), JetpackItem.time(equipped().charge()));
        var stored = chest.store();
        chest = null;
        flight.tick(this, false);
        flight = new JetpackFlight<>();
        chest = JetpackStack.load(stored);
        cross(entrance, Expeditions.Result.ENTERED);
        assertEquals(MINING, member().dimension());
        assertEquals(new Jetpack(GearRarity.COMMON, 77), equipped().charge());
        standing = false;
        flight.input(this, true);
        flight.tick(this, false);
        assertEquals(2, equipped().charge().remaining());
        standing = true;
        for (int tick = 0; tick < 2; tick++) flight.tick(this, false);
        assertEquals(3, equipped().charge().remaining());
    }
}
