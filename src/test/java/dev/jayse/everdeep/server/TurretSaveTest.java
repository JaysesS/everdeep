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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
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
    void aPreparationSaveKeepsBothInstallations() throws IOException {
        var second = new Cell(-20, 72, -2);
        assertTrue(siege.installWeapon(owner, tower, Weapon.Kind.TURRET, GearRarity.COMMON, 5, () -> true));
        assertTrue(siege.installWeapon(owner, second, Weapon.Kind.TURRET, GearRarity.LEGENDARY, 6, () -> true));
        siege.loadWeapon(owner, second, Weapon.Kind.TURRET, 8);
        var saved = save();
        var loaded = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(List.of(tower, second), loaded.installedWeapons());
        assertEquals(siege.weaponAt(tower), loaded.weaponAt(tower));
        assertEquals(siege.weaponAt(second), loaded.weaponAt(second));
    }

    @Test
    void format14KeepsBothArrowCountsAndTheInBattleInstallationDelay() throws Exception {
        // Saved with the 571b71f mod, before the introduction of the launcher.
        try (var input = getClass().getResourceAsStream("turrets-v14.snbt")) {
            assertNotNull(input);
            var old = TagParser.parseTag(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            var migrated = SiegeData.load(old, ZOMBIES, 4088).siege();
            var ready = new Cell(-2, 70, 0);
            var waiting = new Cell(-2, 70, 1);
            assertEquals(List.of(ready, waiting), migrated.installedWeapons());
            assertEquals(new Weapon(Weapon.Kind.TURRET, GearRarity.LEGENDARY, 60, 0, 0),
                    migrated.weaponAt(ready).orElseThrow());
            assertEquals(new Weapon(Weapon.Kind.TURRET, GearRarity.EPIC, 23, 1, 4098),
                    migrated.weaponAt(waiting).orElseThrow());
            old.putInt("format", 13);
            old.remove("turrets");
            assertTrue(SiegeData.load(old, ZOMBIES).siege().installedWeapons().isEmpty());
        }
    }

    @Test
    void anOlderChunkCannotGiveTheOtherWeaponsRarityOrAmmunitionDuringPreparation() throws IOException {
        assertTrue(siege.installWeapon(owner, tower, Weapon.Kind.TURRET, GearRarity.LEGENDARY, 1, () -> true));
        assertEquals(60, siege.loadWeapon(owner, tower, Weapon.Kind.TURRET, 60));
        var saved = save();
        var data = SiegeData.load(saved, ZOMBIES, 1);
        var game = data.siege();
        assertEquals(Siege.Stage.PREPARATION, game.view().orElseThrow().stage());
        var oldBlock = Weapon.Kind.LAUNCHER;
        assertEquals(0, game.loadWeapon(owner, tower, oldBlock, 1));
        assertTrue(game.dismantleWeapon(owner, tower, oldBlock, false, () -> fail()).isEmpty());
        assertTrue(game.removeWeapon(tower, oldBlock).isEmpty());
        assertTrue(game.weaponAt(tower).isEmpty());
        assertTrue(game.installWeapon(owner, tower, oldBlock, GearRarity.COMMON, 2, () -> true));
        var actual = game.dismantleWeapon(owner, tower, oldBlock, false, () -> true).orElseThrow();
        assertEquals(GearRarity.COMMON, actual.item().orElseThrow());
        assertEquals(0, actual.ammo());
        var breach = SiegeData.load(saved, ZOMBIES, 1).siege();
        assertTrue(breach.removeWeapon(tower, oldBlock).isEmpty());
        assertTrue(breach.weaponAt(tower).isEmpty());
        var inspected = SiegeData.load(saved, ZOMBIES, 1).siege();
        assertFalse(inspected.discardUnmatchedWeapon(tower, Weapon.Kind.TURRET));
        assertEquals(60, inspected.weaponAt(tower).orElseThrow().ammo());
        assertTrue(inspected.discardUnmatchedWeapon(tower, oldBlock));
        assertTrue(inspected.weaponAt(tower).isEmpty());
        assertFalse(inspected.discardUnmatchedWeapon(tower, oldBlock));
        var missing = SiegeData.load(saved, ZOMBIES, 1).siege();
        assertTrue(missing.discardUnmatchedWeapon(tower, null));
        assertTrue(missing.installWeapon(owner, tower, oldBlock, GearRarity.COMMON, 2, () -> true));
        assertEquals(0, missing.weaponAt(tower).orElseThrow().ammo());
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
        assertEquals(2, loaded.removeWeapon(other, Weapon.Kind.LAUNCHER).orElseThrow().ammo());
        assertTrue(loaded.removeWeapon(other, Weapon.Kind.LAUNCHER).isEmpty());
    }
}
