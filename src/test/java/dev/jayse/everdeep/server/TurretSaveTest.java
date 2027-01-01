package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Turret;
import dev.jayse.everdeep.siege.Wave;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class TurretSaveTest implements Turret.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell tower = new Cell(-20, 72, -3);
    private final Participant owner = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(owner);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final List<Turret.Shot> hits = new ArrayList<>();

    @Override public Turret.Target target(UUID id) { return new Turret.Target(id, -26, 73, -4); }
    @Override public boolean visible(Cell pos, Turret.Target target) { return true; }
    @Override public void hit(Turret.Shot shot) { hits.add(shot); }

    private CompoundTag save() throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(new SiegeData(siege).save(new CompoundTag(), null), new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    @Test
    void theFirstShotIsNotReplayedAndAnOlderClockCannotStallTheWeapon() throws IOException {
        assertTrue(siege.installTurret(owner, tower, GearRarity.EPIC, 0, () -> true));
        siege.loadTurret(owner, tower, 2);
        siege.advance(wave.preparationTicks(), team);
        siege.deploy(group -> new UUID(2, 1));
        assertTrue(siege.fireTurret(tower, 300, this));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var tag = save();
        var loaded = SiegeData.load(tag, ZOMBIES, 302).siege();
        assertEquals(siege.turretAt(tower), loaded.turretAt(tower));
        int interval = loaded.turretAt(tower).orElseThrow().interval();
        assertFalse(loaded.fireTurret(tower, 302, this));
        assertTrue(loaded.resume(owner.id(), loaded.battleId(), team));
        assertFalse(loaded.fireTurret(tower, 300 + interval - 1, this));
        assertTrue(loaded.fireTurret(tower, 300 + interval, this));
        assertEquals(2, hits.size());
        assertEquals(0, hits.getLast().remaining());

        var older = SiegeData.load(tag, ZOMBIES, 100).siege();
        assertTrue(older.resume(owner.id(), older.battleId(), team));
        assertFalse(older.fireTurret(tower, 100 + interval - 1, this));
        assertTrue(older.fireTurret(tower, 100 + interval, this));
        assertEquals(0, hits.getLast().remaining());
    }

    @Test
    void aPreparationSaveKeepsBothInstallationsAndAnOldWorldStartsWithNone() throws IOException {
        var second = new Cell(-20, 72, -2);
        assertTrue(siege.installTurret(owner, tower, GearRarity.COMMON, 5, () -> true));
        assertTrue(siege.installTurret(owner, second, GearRarity.LEGENDARY, 6, () -> true));
        siege.loadTurret(owner, second, 8);
        var saved = save();
        var loaded = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(List.of(tower, second), loaded.installedTurrets());
        assertEquals(siege.turretAt(tower), loaded.turretAt(tower));
        assertEquals(siege.turretAt(second), loaded.turretAt(second));
        saved.putInt("format", 13);
        saved.remove("turrets");
        assertTrue(SiegeData.load(saved, ZOMBIES).siege().installedTurrets().isEmpty());
    }
}
