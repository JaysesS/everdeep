package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Weapon;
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

class TurretSaveTest implements Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell tower = new Cell(-20, 72, -3);
    private final Participant owner = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(owner);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final List<Weapon.Shot> hits = new ArrayList<>();

    @Override public Weapon.Target target(UUID id) { return new Weapon.Target(id, -26, 73, -4); }
    @Override public boolean visible(Cell pos, Weapon.Target target) { return true; }
    @Override public boolean exposed(Weapon.Target impact, Weapon.Target target) { return fail(); }
    @Override public void hit(Weapon.Shot shot) { hits.add(shot); }

    private CompoundTag save() throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(new SiegeData(siege).save(new CompoundTag(), null), new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    @Test
    void theFirstShotIsNotReplayedAndAnOlderClockCannotStallTheWeapon() throws IOException {
        assertTrue(siege.installWeapon(owner, tower, Weapon.Kind.TURRET, GearRarity.EPIC, 0, () -> true));
        siege.loadWeapon(owner, tower, Weapon.Kind.TURRET, 2);
        siege.advance(wave.preparationTicks(), team);
        siege.deploy(group -> new UUID(2, 1));
        assertTrue(siege.fireWeapon(tower, 300, this));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var tag = save();
        var loaded = SiegeData.load(tag, ZOMBIES, 302).siege();
        assertEquals(siege.weaponAt(tower), loaded.weaponAt(tower));
        int interval = loaded.weaponAt(tower).orElseThrow().interval();
        assertFalse(loaded.fireWeapon(tower, 302, this));
        assertTrue(loaded.resume(owner.id(), loaded.battleId(), team));
        assertFalse(loaded.fireWeapon(tower, 300 + interval - 1, this));
        assertTrue(loaded.fireWeapon(tower, 300 + interval, this));
        assertEquals(2, hits.size());
        assertEquals(0, hits.getLast().remaining());

        var older = SiegeData.load(tag, ZOMBIES, 100).siege();
        assertTrue(older.resume(owner.id(), older.battleId(), team));
        assertFalse(older.fireWeapon(tower, 100 + interval - 1, this));
        assertTrue(older.fireWeapon(tower, 100 + interval, this));
        assertEquals(0, hits.getLast().remaining());
    }

    @Test
    void aPreparationSaveKeepsBothInstallationsAndAnOldWorldStartsWithNone() throws IOException {
        var second = new Cell(-20, 72, -2);
        assertTrue(siege.installWeapon(owner, tower, Weapon.Kind.TURRET, GearRarity.COMMON, 5, () -> true));
        assertTrue(siege.installWeapon(owner, second, Weapon.Kind.TURRET, GearRarity.LEGENDARY, 6, () -> true));
        siege.loadWeapon(owner, second, Weapon.Kind.TURRET, 8);
        var saved = save();
        var loaded = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(List.of(tower, second), loaded.installedWeapons());
        assertEquals(siege.weaponAt(tower), loaded.weaponAt(tower));
        assertEquals(siege.weaponAt(second), loaded.weaponAt(second));
        saved.putInt("format", 14);
        var old = saved.getList("weapons", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (var item : old) {
            var entry = (CompoundTag) item;
            entry.remove("kind");
            entry.putInt("arrows", entry.getInt("ammo"));
            entry.remove("ammo");
        }
        saved.put("turrets", old);
        saved.remove("weapons");
        var migrated = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(siege.weaponAt(second), migrated.weaponAt(second));
        saved.putInt("format", 13);
        saved.remove("turrets");
        assertTrue(SiegeData.load(saved, ZOMBIES).siege().installedWeapons().isEmpty());
    }

    @Test
    void aMixedBatteryRetainsItsIndividualAmmunitionAndDelaysAfterRestart() throws IOException {
        var other = new Cell(-20, 72, -2);
        siege.advance(wave.preparationTicks(), team);
        assertTrue(siege.installWeapon(owner, other, Weapon.Kind.LAUNCHER, GearRarity.EPIC, 11, () -> true));
        assertTrue(siege.installWeapon(owner, tower, Weapon.Kind.TURRET, GearRarity.EPIC, 11, () -> true));
        assertEquals(2, siege.loadWeapon(owner, other, Weapon.Kind.LAUNCHER, 2));
        assertEquals(3, siege.loadWeapon(owner, tower, Weapon.Kind.TURRET, 3));
        var loaded = SiegeData.load(save(), ZOMBIES, 12).siege();
        assertEquals(siege.weaponAt(other), loaded.weaponAt(other));
        assertEquals(siege.weaponAt(tower), loaded.weaponAt(tower));
        assertEquals(0, loaded.loadWeapon(owner, other, Weapon.Kind.TURRET, 1));
        assertEquals(0, loaded.loadWeapon(owner, tower, Weapon.Kind.LAUNCHER, 1));
        assertEquals(2, loaded.removeWeapon(other).orElseThrow().ammo());
        assertTrue(loaded.removeWeapon(other).isEmpty());
    }
}
