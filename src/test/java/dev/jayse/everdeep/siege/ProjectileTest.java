package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

public class ProjectileTest implements Weapon.Field {
    public static void land(Siege game, long firedAt, Weapon.Field field) {
        for (long tick = firedAt + 1; !game.projectiles().isEmpty(); tick++) {
            assertTrue(game.advanceProjectiles(tick, field));
        }
        assertTrue(game.projectiles().isEmpty());
    }

    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = core.offset(4, 0, 0);
    private final UUID first = new UUID(2, 1);
    private final UUID second = new UUID(2, 2);
    private final UUID ordinary = new UUID(0, 1);
    private final Participant player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(player);
    private final Wave wave = new Wave(1, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH)));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Map<UUID, Weapon.Target> mobs = new HashMap<>();
    private final List<Projectile.Path> paths = new ArrayList<>();
    private final List<Weapon.Shot> impacts = new ArrayList<>();
    private boolean wall;
    private boolean westWall;

    @Override public Weapon.Target target(UUID id) { return mobs.get(id); }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) {
        if (westWall) return path.entry(-1, 70, 3, 0, 72, 4);
        return wall ? path.entry(6, 70, 0, 7, 72, 1) : null;
    }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) { paths.add(path); }
    @Override public void hit(Weapon.Shot shot) { impacts.add(shot); }

    private void fire(Weapon.Kind kind) {
        assertTrue(siege.installWeapon(player, gun, kind, GearRarity.COMMON, 0, () -> true));
        assertEquals(4, siege.loadWeapon(player, gun, kind, 4));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(first, second).iterator();
        assertTrue(siege.deploy(group -> ids.next()));
        mobs.put(first, new Weapon.Target(first, 9.5, 70.5, .5));
        mobs.put(second, new Weapon.Target(second, 9.5, 70.5, 5));
        mobs.put(ordinary, new Weapon.Target(ordinary, 2.5, 70.5, .5));
        assertTrue(siege.fireWeapon(gun, 1, this));
        assertEquals(3, siege.weaponAt(gun).orElseThrow().ammo());
        assertFalse(siege.advanceProjectiles(1, this));
        assertTrue(siege.advanceProjectiles(2, this));
        assertFalse(siege.advanceProjectiles(2, this));
        assertEquals(1, paths.size());
        assertTrue(impacts.isEmpty());
    }

    @Test
    void aGlancingStoneAtCoordinateZeroStillReachesTheNearSideOfTheWall() {
        var source = new Cell(1, 70, 0);
        assertTrue(siege.installWeapon(player, source, Weapon.Kind.LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(player, source, Weapon.Kind.LAUNCHER, 1));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var ids = List.of(first, second).iterator();
        assertTrue(siege.deploy(group -> ids.next()));
        mobs.put(first, new Weapon.Target(first, -.5, 70.5, 4.8));
        assertTrue(siege.fireWeapon(source, 1, this));
        westWall = true;
        mobs.put(second, new Weapon.Target(second, .75, 70.5, 3.8));
        land(siege, 1, this);
        var shot = impacts.getFirst();
        assertTrue(shot.blocked());
        assertEquals(0, shot.point().x(), 1e-12);
        assertEquals(List.of(mobs.get(second)), shot.hits());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void firstModelChecksTheDistancePerActiveTick(Weapon.Kind kind) {
        fire(kind);
        assertEquals(kind == Weapon.Kind.TURRET ? 2.5 : 1.5, paths.getFirst().to().x());
    }

    private void finish() {
        land(siege, 2, this);
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void movingAwayDoesNotBendTheTrajectoryAndMissesAtTheRangeLimit(Weapon.Kind kind) {
        fire(kind);
        mobs.put(first, new Weapon.Target(first, 9.5, 70.5, 4));
        finish();
        assertEquals(1, impacts.size());
        var miss = impacts.getFirst();
        assertTrue(miss.hits().isEmpty());
        assertFalse(miss.blocked());
        assertEquals(.5 + miss.range(), miss.point().x(), 1e-8);
        for (var path : paths) {
            assertEquals(.5, path.to().z());
            assertEquals(70.5, path.to().y());
        }
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void theFirstLiveWaveBodyInterceptsEvenBetweenTwoSamples(Weapon.Kind kind) {
        fire(kind);
        mobs.put(second, new Weapon.Target(second, 4.25, 70.5, .5, .03, .1, .03));
        finish();
        assertEquals(1, impacts.size());
        var impact = impacts.getFirst();
        assertEquals(List.of(mobs.get(second)), impact.hits());
        assertEquals(4.22, impact.point().x(), 1e-8);
        assertFalse(impact.blocked());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aNewWallStopsTheProjectileAndShieldsEnemiesOnItsFarSide(Weapon.Kind kind) {
        fire(kind);
        wall = true;
        mobs.put(first, new Weapon.Target(first, 7.5, 70.5, .5));
        mobs.put(second, new Weapon.Target(second, 5.5, 70.5, 1.5));
        finish();
        var impact = impacts.getFirst();
        assertTrue(impact.blocked());
        assertEquals(6, impact.point().x(), 1e-8);
        var expected = kind == Weapon.Kind.TURRET ? List.of() : List.of(mobs.get(second));
        assertEquals(expected, impact.hits());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aWallWinsAnExactTieWithTheFirstBody(Weapon.Kind kind) {
        fire(kind);
        wall = true;
        mobs.put(first, new Weapon.Target(first, 6.3, 70.5, .5));
        finish();
        assertEquals(1, impacts.size());
        assertTrue(impacts.getFirst().blocked());
        assertTrue(impacts.getFirst().hits().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void anEnemyMovingBehindTheProjectileCannotBeHitRetroactively(Weapon.Kind kind) {
        fire(kind);
        mobs.put(first, new Weapon.Target(first, .8, 70.5, .5));
        finish();
        assertTrue(impacts.getFirst().hits().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aDeadTargetIsPassedAndTheShotOutlivesTheBreachedWeapon(Weapon.Kind kind) {
        fire(kind);
        assertTrue(siege.enemyDied(first, team));
        mobs.put(second, new Weapon.Target(second, 10.25, 70.5, .5));
        var drop = siege.removeWeapon(gun, kind).orElseThrow();
        assertEquals(kind, drop.kind());
        assertEquals(3, drop.ammo());
        assertTrue(drop.item().isEmpty());
        assertTrue(siege.removeWeapon(gun, kind).isEmpty());
        finish();
        assertEquals(1, impacts.size());
        assertEquals(List.of(mobs.get(second)), impacts.getFirst().hits());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aVictoryCancelsUnfinishedShotsAndKeepsOnlyUnusedAmmo(Weapon.Kind kind) {
        fire(kind);
        assertTrue(siege.enemyDied(first, team));
        assertTrue(siege.enemyDied(second, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        finish();
        assertTrue(impacts.isEmpty());
        assertEquals(3, siege.weaponAt(gun).orElseThrow().ammo());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void defeatCancelsBothTheShotAndAnySalvage(Weapon.Kind kind) {
        fire(kind);
        assertTrue(siege.defenderDied(player));
        assertFalse(siege.advanceProjectiles(3, this));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team, part -> {}, center -> {
            assertTrue(siege.removeWeapon(gun, kind).isEmpty());
            assertTrue(siege.projectiles().isEmpty());
        }));
        finish();
        assertTrue(impacts.isEmpty());
    }
}
