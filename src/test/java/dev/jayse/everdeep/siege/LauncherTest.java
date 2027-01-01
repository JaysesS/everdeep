package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Weapon.Kind.LAUNCHER;
import static dev.jayse.everdeep.siege.Weapon.Kind.TURRET;
import static org.junit.jupiter.api.Assertions.*;

class LauncherTest implements Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = core.offset(4, 0, 0);
    private final Participant player = new Participant(new UUID(2, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Map<UUID, Weapon.Target> mobs = new HashMap<>();
    private final Map<UUID, Double> health = new HashMap<>();
    private final List<Weapon.Shot> shots = new ArrayList<>();
    private final UUID first = new UUID(1, 1);
    private final UUID behindWall = new UUID(1, 2);

    private void at(UUID id, double x, double y, double z) {
        mobs.put(id, new Weapon.Target(id, .5 + x, 70.5 + y, .5 + z));
        health.put(id, 20d);
    }

    private void battle(UUID... enemies) {
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        var ids = List.of(enemies).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
    }

    @Override public Weapon.Target target(UUID id) { return mobs.get(id); }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) {
        return path.to().z() < 0 ? Projectile.Contact.START : null;
    }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}
    @Override public void hit(Weapon.Shot shot) {
        shots.add(shot);
        for (var hit : shot.hits()) health.compute(hit.id(), (id, value) -> value - shot.damage());
    }

    @Test
    void scenario23OneStoneOnlyHurtsTheExposedWaveGroupWithinTwoBlocksOfImpact() {
        var second = new UUID(1, 3);
        var far = new UUID(1, 4);
        var above = new UUID(1, 5);
        var ordinary = new UUID(0, 1);
        assertTrue(siege.installWeapon(player, gun, LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(0, siege.loadWeapon(player, gun, TURRET, 1));
        assertEquals(1, siege.loadWeapon(player, gun, LAUNCHER, 1));
        at(first, 9.5, 0, 0);
        at(behindWall, 9, 0, -1);
        at(second, 11.2, 0, 0);
        at(far, 9.5, 0, 3);
        at(above, 9.5, 2.001, 0);
        at(ordinary, 9, 0, 0);
        at(player.id(), 9.2, 0, 0);
        battle(behindWall, far, first, second, above);
        assertTrue(siege.fireWeapon(gun, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertFalse(siege.fireWeapon(gun, 100, this));
        assertEquals(1, shots.size());
        var shot = shots.getFirst();
        assertEquals(LAUNCHER, shot.kind());
        assertEquals(0, shot.remaining());
        assertEquals(List.of(mobs.get(first), mobs.get(second)), shot.hits());
        assertTrue(health.get(first) < 20);
        assertEquals(health.get(first), health.get(second));
        for (var safe : List.of(behindWall, far, above, ordinary, player.id())) assertEquals(20, health.get(safe));
    }

    @ParameterizedTest
    @CsvSource({"4.699,2", "4.7,2", "4.701,1", "-4.7,2", "-4.701,1"})
    void aDiagonalPointExactlyOnTheSphereIsIncluded(double x, int expected) {
        var second = new UUID(1, 3);
        assertTrue(siege.installWeapon(player, gun, LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(player, gun, LAUNCHER, 1));
        mobs.put(first, new Weapon.Target(first, Math.copySign(3.8, x), 70.5, .5));
        mobs.put(second, new Weapon.Target(second, x, 70.5, 2.1));
        health.put(first, 20d);
        health.put(second, 20d);
        battle(first, second);
        assertTrue(siege.fireWeapon(gun, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(expected, shots.getFirst().hits().size());
    }

    @ParameterizedTest
    @CsvSource({"64.929,2,false", "64.93,2,false", "64.931,1,false", "64.93000000000002,1,false",
            "64.93,2,true", "64.93000000000002,1,true"})
    void aSphereCanCrossIntoLargerWorldCoordinates(double x, int expected, boolean reverse) {
        var pos = reverse ? new Cell(67, 65, 65) : new Cell(60, 63, 63);
        var base = pos.offset(-5, 0, 0);
        var group = Wave.announce(1, 1, base, ZOMBIES);
        var game = new Siege(ZOMBIES, Siege.View.preparation(base, 1000, group));
        var second = new UUID(1, 3);
        assertTrue(game.installWeapon(player, pos, LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, game.loadWeapon(player, pos, LAUNCHER, 1));
        var left = reverse ? second : first;
        var right = reverse ? first : second;
        mobs.put(left, new Weapon.Target(left, 63.97, 63.98, 63.98, 0, .9, .3));
        mobs.put(right, new Weapon.Target(right, x, 65.18, 65.26, 0, .9, .3));
        health.put(first, 20d);
        health.put(second, 20d);
        assertTrue(game.advance(group.preparationTicks(), List.of(player)));
        var ids = List.of(first, second).iterator();
        assertTrue(game.deploy(enemy -> ids.hasNext() ? ids.next() : null));
        assertTrue(game.fireWeapon(pos, 1, this));
        ProjectileTest.land(game, 1, this);
        assertEquals(expected, shots.getFirst().hits().size());
    }

    @ParameterizedTest
    @CsvSource({"false,7.4,1", "true,7.4,1", "false,7.399999999999999,3", "true,7.400000000000001,1"})
    void swappingAxesAtEqualRangeKeepsUuidPriority(boolean reverse, double otherX, int expected) {
        var pos = new Cell(3, 70, 3);
        var other = new UUID(1, 3);
        assertTrue(siege.installWeapon(player, pos, LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(player, pos, LAUNCHER, 1));
        mobs.put(first, new Weapon.Target(first, 4.1, 71.5, 7.4));
        mobs.put(other, new Weapon.Target(other, otherX, 71.5, 4.1));
        health.put(first, 20d);
        health.put(other, 20d);
        if (reverse) battle(other, first);
        else battle(first, other);
        assertTrue(siege.fireWeapon(pos, 1, this));
        ProjectileTest.land(siege, 1, this);
        assertEquals(new UUID(1, expected), shots.getFirst().hits().getFirst().id());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,10,60", "UNCOMMON,11,50", "RARE,12,40", "EPIC,13,34", "LEGENDARY,14,30"})
    void firstModelChecksEachRangeAndIntervalAndOneStack(GearRarity rarity, int range, int interval) {
        assertTrue(siege.installWeapon(player, gun, LAUNCHER, rarity, 0, () -> true));
        assertFalse(siege.installWeapon(player, gun, TURRET, rarity, 0, () -> fail()));
        assertEquals(64, siege.loadWeapon(player, gun, LAUNCHER, 65));
        battle(first);
        assertFalse(siege.fireWeapon(gun, 0, this));
        at(first, range + .001, 0, 0);
        assertFalse(siege.fireWeapon(gun, 1, this));
        at(first, range, 0, 0);
        assertTrue(siege.fireWeapon(gun, 2, this));
        ProjectileTest.land(siege, 2, this);
        assertEquals(63, shots.getFirst().remaining());
        assertEquals(range, shots.getFirst().range());
        assertEquals(5, shots.getFirst().damage());
        assertFalse(siege.fireWeapon(gun, 1 + interval, this));
        assertTrue(siege.fireWeapon(gun, 2 + interval, this));
        assertEquals(62, siege.weaponAt(gun).orElseThrow().ammo());
    }
}
