package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillSaveTest implements AutoDrill.Ground {
    private static final String STOCK = "minecraft:cobblestone";
    private final Cell core = new Cell(-4, 70, 10);
    private final Cell machine = new Cell(-17, 0, 38);
    private final Set<Cell> removed = new HashSet<>();
    private Cell barrier;
    private boolean neighbourLoaded = true;

    @Override public boolean loaded(Cell first, Cell last) {
        return neighbourLoaded || last.x() < -16;
    }

    public AutoDrill.Target target(Cell part) {
        assertFalse(removed.contains(part), "repeated cell " + part);
        if (part.equals(barrier)) return AutoDrill.Surface.BARRIER;
        return new AutoDrill.Rock(1.5f, HandDrill.Level.IRON);
    }

    public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
        assertTrue(removed.add(part));
        return Optional.of(Map.of(STOCK, 1));
    }

    private Siege reload(Siege siege) throws IOException {
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(saved, new DataOutputStream(bytes));
        var tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return SiegeData.load(tag, ZOMBIES).siege();
    }

    @Test
    void resumeWithTheSameLayerTimeFuelAndNextUnminedCell() throws IOException {
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 1, core, ZOMBIES)));
        assertTrue(siege.installDrill(MINING, machine, GearRarity.LEGENDARY, () -> true));
        assertEquals(1, siege.fuelDrill(machine, 1));
        var initial = siege.drillAt(machine).orElseThrow();
        int ticks = initial.seconds() * 20;
        for (int i = 1; i < ticks; i++) siege.runDrill(machine, this, List.of());
        var resumed = reload(siege);
        assertEquals(siege.drillAt(machine), resumed.drillAt(machine));
        assertTrue(removed.isEmpty());
        resumed.runDrill(machine, this, List.of());
        int area = initial.side() * initial.side();
        long first = Math.min(initial.fuel(), area);
        assertEquals(first, removed.size());
        var saved = reload(resumed);
        assertEquals(resumed.drillAt(machine), saved.drillAt(machine));
        assertEquals(BigInteger.valueOf(first), saved.view().orElseThrow().assets().stock().get(STOCK));
        assertEquals(area, saved.fuelDrill(machine, area));
        neighbourLoaded = false;
        var partial = saved.drillAt(machine).orElseThrow();
        assertFalse(saved.runDrill(machine, this, List.of()));
        assertEquals(partial, saved.drillAt(machine).orElseThrow());
        assertEquals(first, removed.size());
        neighbourLoaded = true;
        saved.runDrill(machine, this, List.of());
        assertEquals(area, removed.size());
        var complete = saved.drillAt(machine).orElseThrow();
        assertEquals(1, complete.depth());
        assertEquals(initial.fuel() * (area + 1) - area, complete.fuel());
        var again = reload(saved);
        assertEquals(complete, again.drillAt(machine).orElseThrow());
        assertEquals(BigInteger.valueOf(area), again.view().orElseThrow().assets().stock().get(STOCK));
    }

    @Test
    void twoDevicesRetainTheirOwnFuelBeforeTheCoreExists() throws IOException {
        var siege = new Siege(ZOMBIES);
        var second = new Cell(12, -9, 3);
        assertTrue(siege.installDrill(MINING, machine, GearRarity.UNCOMMON, () -> true));
        assertTrue(siege.installDrill(MINING, second, GearRarity.EPIC, () -> true));
        siege.fuelDrill(machine, 2);
        siege.fuelDrill(second, 1);
        var saved = reload(siege);
        assertEquals(siege.drillAt(machine), saved.drillAt(machine));
        assertEquals(siege.drillAt(second), saved.drillAt(second));
    }

    @Test
    void upgradingAFormatTenWorldStartsWithNoPhantomMachines() {
        var old = new SiegeData(ZOMBIES).save(new CompoundTag(), null);
        old.putInt("format", 10);
        old.remove("autoDrills");
        var data = SiegeData.load(old, ZOMBIES);
        assertTrue(data.readable());
        assertTrue(data.siege().installedDrills().isEmpty());
        assertEquals(SiegeData.FORMAT, data.save(new CompoundTag(), null).getInt("format"));
    }

    @Test
    void aBlockedColumnRemainsClosedAcrossRestart() throws IOException {
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 1, core, ZOMBIES)));
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        siege.fuelDrill(machine, 2);
        barrier = new Cell(machine.x(), machine.y() - 1, machine.z());
        int ticks = siege.drillAt(machine).orElseThrow().seconds() * 20;
        for (int i = 0; i < ticks; i++) siege.runDrill(machine, this, List.of());
        assertEquals(8, removed.size());
        var restored = reload(siege);
        for (int i = 0; i < ticks; i++) restored.runDrill(machine, this, List.of());
        assertEquals(16, removed.size());
        assertFalse(removed.contains(new Cell(machine.x(), machine.y() - 2, machine.z())));
    }

    @Test
    void formatElevenContinuesStoneWithOnlyTheRemainingTick() {
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 1, core, ZOMBIES)));
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        siege.fuelDrill(machine, 1);
        var drill = siege.drillAt(machine).orElseThrow();
        for (int i = 1; i < drill.seconds() * 20; i++) siege.runDrill(machine, this, List.of());
        var legacy = new SiegeData(siege).save(new CompoundTag(), null);
        legacy.putInt("format", 11);
        var device = legacy.getList("autoDrills", CompoundTag.TAG_COMPOUND).getCompound(0);
        device.remove("duration");
        device.remove("stopped");
        var restored = SiegeData.load(legacy, ZOMBIES).siege();
        assertTrue(restored.runDrill(machine, this, List.of()));
        assertEquals(9, removed.size());
        assertEquals(drill.fuel() - 9, restored.drillAt(machine).orElseThrow().fuel());
    }
}
