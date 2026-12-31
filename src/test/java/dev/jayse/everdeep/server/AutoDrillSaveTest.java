package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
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

    public boolean stone(Cell part) {
        assertFalse(removed.contains(part), "repeated cell " + part);
        return true;
    }

    public Map<String, Integer> mine(Cell part) {
        assertTrue(removed.add(part));
        return Map.of(STOCK, 1);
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
        assertEquals(11, data.save(new CompoundTag(), null).getInt("format"));
    }
}
