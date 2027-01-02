package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.WeaponItem;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ProjectileTest;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Research.Technology.LONG_SHOT;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Weapon.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class LongShotTest implements Weapon.Field {
    private final Cell core = new Cell(0, 68, 0);
    private final Cell west = new Cell(-21, 70, 0);
    private final Cell east = new Cell(21, 70, 0);
    private final Participant one = new Participant(new UUID(1, 1), OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(one, two);
    private final List<Component> left = new ArrayList<>();
    private final List<Component> right = new ArrayList<>();
    private final Wave wave = Wave.announce(1, 2, core, ZOMBIES);
    private Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave), 2,
            new Siege.History(1, 0, 0, 0, Set.of(), 1), Set.of());
    private Weapon.Target enemy = new Weapon.Target(new UUID(2, 1), .5, 70.5, .5);

    @Override public Weapon.Target target(UUID id) { return enemy.id().equals(id) ? enemy : null; }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) { return null; }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}
    @Override public void hit(Weapon.Shot shot) {
        assertEquals(1, shot.hits().size());
        var viewers = List.of(new WeaponFire.Viewer(new Vec3(0, 70, 2), left::add),
                new WeaponFire.Viewer(new Vec3(1, 70, 2), right::add));
        WeaponFire.apply(shot, (id, damage) -> {
            assertEquals(enemy.id(), id);
            assertEquals(6, damage);
            return new WeaponFire.Health(Component.literal("A"), 20 - damage);
        }, viewers);
    }

    private void install(Cell pos, Weapon.Kind kind, GearRarity rarity) {
        assertTrue(siege.installWeapon(one, pos, kind, rarity, 0, () -> true));
        assertEquals(1, siege.loadWeapon(two, pos, kind, 1));
    }

    private Weapon weapon(Cell pos) { return siege.weaponAt(pos).orElseThrow(); }

    private void study() {
        assertTrue(siege.propose(siege.research().revision(), one.id(), LONG_SHOT, team));
        long vote = siege.research().revision();
        for (var player : team) assertTrue(siege.voteResearch(vote, player.id(), true, 1, team));
    }

    private void start() {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(g -> enemy.id()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyTheStudiedLegendaryTurretReachesTwentyOneBlocks(boolean studied) {
        install(west, TURRET, GearRarity.COMMON);
        install(east, TURRET, GearRarity.LEGENDARY);
        if (studied) study();
        start();
        assertFalse(siege.fireWeapon(west, 1, this));
        assertEquals(studied, siege.fireWeapon(east, 1, this));
        assertEquals(1, weapon(west).ammo());
        assertEquals(studied ? 0 : 1, weapon(east).ammo());
        if (!studied) {
            assertTrue(siege.projectiles().isEmpty());
            return;
        }
        assertTrue(siege.advanceProjectiles(2, this));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(1, siege.projectiles().size());
        assertEquals(24, siege.projectiles().getFirst().range());
        ProjectileTest.land(siege, 2, this);
        assertEquals(List.of(Component.translatable("everdeep.turret.shot", Component.literal("A"), 14f,
                Component.translatable("everdeep.turret.ammo", 0, Weapon.CAPACITY), 24)), left);
        assertEquals(left, right);
        assertEquals(0, weapon(east).ammo());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,12,30", "UNCOMMON,14,25", "RARE,16,20", "EPIC,18,17", "LEGENDARY,20,15"})
    void firstModelAddsFourToAllTiersWithoutChangingTheInterval(GearRarity rarity, int base, int delay) {
        install(west, TURRET, rarity);
        var original = weapon(west);
        assertEquals(base, siege.weaponRange(original));
        assertEquals(delay, original.interval());
        study();
        install(east, TURRET, rarity);
        int range = base + 4;
        for (var pos : List.of(west, east)) {
            var weapon = weapon(pos);
            assertEquals(range, siege.weaponRange(weapon));
            assertEquals(original.interval(), weapon.interval());
            assertEquals(Component.translatable("everdeep.turret.stats", range, delay / 20.0),
                    WeaponItem.stats(weapon, siege.weaponRange(weapon)));
            assertEquals(Component.translatable("everdeep.turret.ranges", base, range, delay / 20.0),
                    WeaponItem.inventoryStats(weapon));
        }
        start();
        double edge = west.x() + .5 + range;
        enemy = new Weapon.Target(enemy.id(), Math.nextUp(edge), 70.5, .5);
        assertFalse(siege.fireWeapon(west, 1, this));
        assertEquals(1, weapon(west).ammo());
        enemy = new Weapon.Target(enemy.id(), edge, 70.5, .5);
        assertTrue(siege.fireWeapon(west, 1, this));
        assertEquals(1, siege.loadWeapon(one, west, TURRET, 1));
        for (int tick = 2; tick <= delay; tick++) {
            siege.advanceProjectiles(tick, this);
            assertFalse(siege.fireWeapon(west, tick, this));
        }
        assertEquals(1, left.size());
        assertEquals(left, right);
        siege.advanceProjectiles(1 + delay, this);
        assertTrue(siege.fireWeapon(west, 1 + delay, this));
        assertEquals(0, weapon(west).ammo());
    }

    @Test
    void longShotNeverExtendsAStoneLauncher() {
        install(west, LAUNCHER, GearRarity.LEGENDARY);
        var launcher = weapon(west);
        study();
        assertEquals(launcher.range(), siege.weaponRange(launcher));
        assertEquals(WeaponItem.stats(launcher), WeaponItem.inventoryStats(launcher));
        start();
        enemy = new Weapon.Target(enemy.id(), west.x() + .5 + launcher.range() + 1, 70.5, .5);
        assertFalse(siege.fireWeapon(west, 1, this));
        assertEquals(1, weapon(west).ammo());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,12", "UNCOMMON,14", "RARE,16", "EPIC,18", "LEGENDARY,20"})
    void arrowsAlreadyInFlightBeforeLongShotTookEffectKeepTheirOriginalRange(GearRarity rarity, int range) {
        install(west, TURRET, rarity);
        start();
        enemy = new Weapon.Target(enemy.id(), west.x() + 10.5, 70.5, .5);
        assertTrue(siege.fireWeapon(west, 1, this));
        assertTrue(siege.advanceProjectiles(2, this));
        // In 13.02 the world knew the technology but fired at the base range.
        siege.restoreResearch(new Research(2, Set.of(LONG_SHOT), LONG_SHOT, 0, Map.of()));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertEquals(1, siege.projectiles().size());
        assertEquals(range, siege.projectiles().getFirst().range());
        assertEquals(range + 4, siege.weaponRange(weapon(west)));
        ProjectileTest.land(siege, 2, this);
        assertEquals(0, weapon(west).ammo());
        assertEquals(List.of(Component.translatable("everdeep.turret.shot", Component.literal("A"), 14f,
                Component.translatable("everdeep.turret.ammo", 0, Weapon.CAPACITY), range)), left);
        assertEquals(left, right);
    }
}
