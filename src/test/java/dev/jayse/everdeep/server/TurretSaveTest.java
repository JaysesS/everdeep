package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ProjectileTest;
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
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) { return null; }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}
    @Override public void hit(Weapon.Shot shot) { hits.add(shot); }

    private CompoundTag save() throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(new SiegeData(siege).save(new CompoundTag(), null), new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void theFirstShotIsNotReplayedAndAnOlderClockCannotStallTheWeapon(Weapon.Kind kind) throws IOException {
        assertTrue(siege.installWeapon(owner, tower, kind, GearRarity.EPIC, 0, () -> true));
        siege.loadWeapon(owner, tower, kind, 2);
        siege.advance(wave.preparationTicks(), team);
        siege.deploy(group -> new UUID(2, 1));
        assertTrue(siege.fireWeapon(tower, 300, this));
        assertTrue(siege.advanceProjectiles(301, this));
        assertTrue(hits.isEmpty());
        assertTrue(siege.pauseIfNeeded(List.of()));
        var tag = save();
        var loaded = SiegeData.load(tag, ZOMBIES, 302).siege();
        assertEquals(siege.weaponAt(tower), loaded.weaponAt(tower));
        int interval = loaded.weaponAt(tower).orElseThrow().interval();
        assertFalse(loaded.fireWeapon(tower, 302, this));
        assertEquals(siege.projectiles(), loaded.projectiles());
        assertFalse(loaded.advanceProjectiles(303, this));
        assertTrue(loaded.resume(owner.id(), loaded.battleId(), team));
        ProjectileTest.land(loaded, 303, this);
        assertEquals(1, hits.size());
        assertEquals(1, hits.getFirst().remaining());
        // The last step was 301 and the next was 304. Neither skipped tick advances the reload.
        fireWhenReady(loaded, 302 + interval);
        ProjectileTest.land(loaded, 302 + interval, this);
        assertEquals(2, hits.size());
        assertEquals(0, hits.getLast().remaining());

        var older = SiegeData.load(tag, ZOMBIES, 100).siege();
        assertTrue(older.resume(owner.id(), older.battleId(), team));
        ProjectileTest.land(older, 100, this);
        assertEquals(3, hits.size());
        fireWhenReady(older, 100 + interval);
        ProjectileTest.land(older, 100 + interval, this);
        assertEquals(4, hits.size());
        assertEquals(0, hits.getLast().remaining());
    }

    private void fireWhenReady(Siege game, long due) {
        assertTrue(game.weaponTick() < due);
        for (long tick = game.weaponTick() + 1; tick <= due; tick++) {
            game.advanceProjectiles(tick, this);
            assertEquals(tick == due, game.fireWeapon(tower, tick, this));
        }
    }

    @Test
    void theFirstSegmentAfterResumingWaitsForTheChunkContainingTheEnemy() {
        var gun = new Cell(0, 70, 0);
        var enemy = new UUID(2, 1);
        var data = new SiegeData(siege);
        var kind = Weapon.Kind.TURRET;
        var field = new Weapon.Field() {
            boolean present = true;
            public Weapon.Target target(UUID id) { return present ? new Weapon.Target(id, 3.5, 70.5, .5) : null; }
            public Projectile.Contact obstruction(Cell origin, Projectile.Path path) { return null; }
            public void fly(Weapon.Kind type, Projectile.Path path) {}
            public void hit(Weapon.Shot shot) { hits.add(shot); }
        };
        assertTrue(siege.installWeapon(owner, gun, kind, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(owner, gun, kind, 1));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.fireWeapon(gun, 1, field));
        assertTrue(siege.advanceProjectiles(2, field));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var saved = new CompoundTag();
        saved.putUUID("UUID", enemy);
        saved.putString("Dimension", "minecraft:overworld");
        var pos = new ListTag();
        for (double coordinate : new double[]{3.5, 69.6, .5}) pos.add(DoubleTag.valueOf(coordinate));
        saved.put("Pos", pos);
        assertTrue(data.missing.remember(siege, siege.battleId(), enemy, new CompoundTag(), () -> saved));
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES, 2);
        var game = loaded.siege();
        assertTrue(game.resume(owner.id(), game.battleId(), team));
        field.present = false;
        var world = new MissingEnemies.World() {
            boolean ready;
            boolean accepted;
            public boolean present(UUID id) { return field.present; }
            public boolean ready(String dimension, int x, int z) { return ready || x != 0 || z != 0; }
            public boolean restore(UUID id, CompoundTag state) {
                assertEquals(enemy, id);
                if (!accepted) return false;
                field.present = true;
                return true;
            }
        };
        assertFalse(loaded.missing.recover(game, world));
        assertFalse(WeaponFire.beginTick(loaded, 3, field, (x, z) -> world.ready("minecraft:overworld", x, z), cell -> kind));
        assertEquals(siege.projectiles(), game.projectiles());
        world.ready = true;
        assertFalse(loaded.missing.recover(game, world));
        assertFalse(WeaponFire.beginTick(loaded, 4, field, (x, z) -> world.ready("minecraft:overworld", x, z), cell -> kind));
        assertEquals(siege.projectiles(), game.projectiles());
        world.accepted = true;
        assertTrue(loaded.missing.recover(game, world));
        assertTrue(WeaponFire.beginTick(loaded, 5, field, (x, z) -> world.ready("minecraft:overworld", x, z), cell -> kind));
        assertEquals(List.of(field.target(enemy)), hits.getFirst().hits());
    }

    @Test
    void aStoneInFlightSurvivesItsLaunchersRemovalAndCannotHitAgainAfterASecondSave() throws IOException {
        var kind = Weapon.Kind.LAUNCHER;
        assertTrue(siege.installWeapon(owner, tower, kind, GearRarity.RARE, 0, () -> true));
        assertEquals(2, siege.loadWeapon(owner, tower, kind, 2));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> new UUID(2, 1)));
        assertTrue(siege.fireWeapon(tower, 300, this));
        assertEquals(1, siege.removeWeapon(tower, kind).orElseThrow().ammo());
        var data = SiegeData.load(save(), ZOMBIES, 300);
        var restored = data.siege();
        assertTrue(restored.weaponAt(tower).isEmpty());
        assertTrue(restored.removeWeapon(tower, kind).isEmpty());
        ProjectileTest.land(restored, 300, this);
        assertEquals(1, hits.size());
        assertEquals(new UUID(2, 1), hits.getFirst().hits().getFirst().id());
        var after = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES, 314).siege();
        assertTrue(after.projectiles().isEmpty());
        assertFalse(after.advanceProjectiles(315, this));
        assertEquals(1, hits.size());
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
