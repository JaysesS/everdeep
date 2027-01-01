package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ProjectileTest;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class WeaponContactTest implements Weapon.Field {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell gun = new Cell(0, 70, 0);
    private final UUID first = new UUID(2, 1);
    private final UUID second = new UUID(2, 2);
    private final Participant player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Wave wave = new Wave(1, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH)));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Map<UUID, Weapon.Target> mobs = new HashMap<>();
    private final List<Weapon.Shot> shots = new ArrayList<>();
    private BlockPos wall;
    private Set<BlockPos> neighbours = Set.of();
    private Projectile.Point tip = Projectile.Point.center(gun);
    private double minX;
    private double maxX = 1;
    private double height = 1;
    private VoxelShape moving;

    @Override public Weapon.Target target(UUID id) { return mobs.get(id); }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) {
        var shape = moving != null ? moving : Shapes.box(minX, 0, 0, maxX, height, 1);
        return WeaponFire.obstruction(p -> p.equals(wall) || neighbours.contains(p) ? shape : Shapes.empty(), origin, path);
    }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) { tip = path.to(); }
    @Override public void hit(Weapon.Shot shot) { shots.add(shot); }

    private void fire(Weapon.Kind kind, double x, double z) {
        fire(kind, x, 70.5, z);
    }

    private void fire(Weapon.Kind kind, double x, double y, double z) {
        prepare(kind, GearRarity.COMMON, 1);
        mobs.put(first, new Weapon.Target(first, x, y, z));
        assertTrue(siege.fireWeapon(gun, 1, this));
    }

    private void prepare(Weapon.Kind kind, GearRarity rarity, int ammo) {
        assertTrue(siege.installWeapon(player, gun, kind, rarity, 0, () -> true));
        assertEquals(ammo, siege.loadWeapon(player, gun, kind, ammo));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        var ids = List.of(first, second).iterator();
        assertTrue(siege.deploy(group -> ids.next()));
    }

    private long flyTo(double x, double z) {
        long tick = 1;
        var point = new Projectile.Point(x, 70.5, z);
        while (!point.equals(tip)) assertTrue(siege.advanceProjectiles(++tick, this));
        return tick;
    }

    private Weapon.Shot result() {
        ProjectileTest.land(siege, 1, this);
        assertEquals(1, shots.size());
        return shots.getFirst();
    }

    @ParameterizedTest
    @CsvSource({"TURRET,70.5", "TURRET,70.975", "TURRET,69.975",
            "LAUNCHER,70.5", "LAUNCHER,70.975", "LAUNCHER,69.975"})
    void aFenceTouchingTheBarrelStopsAimingBeforeSpendingACharge(Weapon.Kind kind, double y) {
        prepare(kind, GearRarity.COMMON, 1);
        mobs.put(first, new Weapon.Target(first, 6.5, y, .5));
        wall = SiegeData.pos(gun).below();
        moving = Shapes.box(.375, 0, .375, .625, 1.5, .625);
        assertFalse(siege.fireWeapon(gun, 1, this));
        assertEquals(1, siege.weaponAt(gun).orElseThrow().ammo());
        assertTrue(siege.projectiles().isEmpty());
        wall = null;
        assertTrue(siege.fireWeapon(gun, 2, this));
        ProjectileTest.land(siege, 2, this);
        assertEquals(List.of(mobs.get(first)), shots.getFirst().hits());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void anOverlappingTargetDoesNotHideTheFenceAtTheBarrel(Weapon.Kind kind) {
        prepare(kind, GearRarity.COMMON, 1);
        mobs.put(first, new Weapon.Target(first, .5, 70.5, .5));
        wall = SiegeData.pos(gun).below();
        moving = Shapes.box(.375, 0, .375, .625, 1.5, .625);
        assertFalse(siege.fireWeapon(gun, 1, this));
        assertEquals(1, siege.weaponAt(gun).orElseThrow().ammo());
        wall = null;
        assertTrue(siege.fireWeapon(gun, 2, this));
        ProjectileTest.land(siege, 2, this);
        assertEquals(List.of(mobs.get(first)), shots.getFirst().hits());
    }

    @ParameterizedTest
    @CsvSource({"TURRET,0", "TURRET,1", "TURRET,7", "TURRET,40",
            "LAUNCHER,0", "LAUNCHER,1", "LAUNCHER,18", "LAUNCHER,40"})
    void loadingTheDefenceAreaDelaysFlightAndReloadTogether(Weapon.Kind kind, int delay) {
        prepare(kind, GearRarity.LEGENDARY, 2);
        var weapon = siege.weaponAt(gun).orElseThrow();
        mobs.put(first, new Weapon.Target(first, .5 + weapon.range(), 70.5, .5));
        assertTrue(siege.fireWeapon(gun, 1, this));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var data = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES, 1);
        assertTrue(data.siege().resume(player.id(), siege.battleId(), List.of(player)));
        for (long tick = 2; tick < delay + 2; tick++) {
            for (int repeat = 0; repeat < 2; repeat++) {
                assertFalse(WeaponFire.beginTick(data, tick, this, (x, z) -> x != 0 || z != 0, cell -> kind));
            }
            if (tick == 5) data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES, tick);
        }
        var game = data.siege();
        var impacts = new ArrayList<Long>();
        long secondLaunch = 1L + weapon.interval() + delay;
        for (long tick = delay + 2; tick <= secondLaunch + weapon.interval(); tick++) {
            assertTrue(WeaponFire.beginTick(data, tick, this, (x, z) -> true, cell -> kind));
            assertEquals(tick == secondLaunch, game.fireWeapon(gun, tick, this));
            assertTrue(game.projectiles().size() <= 1);
            if (shots.size() > impacts.size()) impacts.add(tick);
        }
        assertEquals(2, impacts.size());
        assertEquals(weapon.interval(), impacts.getLast() - impacts.getFirst());
        for (var hit : shots) assertEquals(List.of(mobs.get(first)), hit.hits());
        assertEquals(0, game.weaponAt(gun).orElseThrow().ammo());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aNewerWorldClockDoesNotReleaseAnotherShotBeforeTheFirstHasLanded(Weapon.Kind kind) {
        prepare(kind, GearRarity.LEGENDARY, 2);
        var weapon = siege.weaponAt(gun).orElseThrow();
        mobs.put(first, new Weapon.Target(first, .5 + weapon.range(), 70.5, .5));
        assertTrue(siege.fireWeapon(gun, 1, this));
        assertTrue(siege.advanceProjectiles(2, this));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var data = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES, 100);
        var game = data.siege();
        assertTrue(game.resume(player.id(), game.battleId(), List.of(player)));
        long due = 100 + weapon.interval() - 1;
        for (long tick = 101; tick <= due; tick++) {
            assertTrue(WeaponFire.beginTick(data, tick, this, (x, z) -> true, cell -> kind));
            assertEquals(tick == due, game.fireWeapon(gun, tick, this));
        }
        assertEquals(1, shots.size());
        assertEquals(1, game.projectiles().size());
    }

    @ParameterizedTest
    @CsvSource({"TURRET,0,2,0", "TURRET,2,2,7", "TURRET,0,5,40", "TURRET,2,5,40",
            "LAUNCHER,0,2,0", "LAUNCHER,2,2,7", "LAUNCHER,0,5,40", "LAUNCHER,2,5,40"})
    void movingWhileAShotIsInFlightCannotSkipReloadOnTheNewCell(Weapon.Kind kind, int z, int placed, int delay) {
        prepare(kind, GearRarity.LEGENDARY, 2);
        var weapon = siege.weaponAt(gun).orElseThrow();
        mobs.put(first, new Weapon.Target(first, weapon.range() - .5, 70.5, 1.5));
        assertTrue(siege.fireWeapon(gun, 1, this));
        assertTrue(siege.advanceProjectiles(2, this));
        var packed = siege.dismantleWeapon(player, gun, kind, false, () -> true).orElseThrow();
        var moved = new Cell(0, 70, z);
        for (long tick = 3; tick <= placed; tick++) assertTrue(siege.advanceProjectiles(tick, this));
        assertTrue(siege.installWeapon(player, moved, kind, packed.item().orElseThrow(), placed, () -> true));
        for (long tick = placed + 1; tick <= 7; tick++) assertTrue(siege.advanceProjectiles(tick, this));
        assertEquals(1, siege.loadWeapon(player, moved, kind, packed.ammo()));
        var game = resumeAfterDelay(kind, 7, delay);
        long due = placed + weapon.interval() + delay;
        var impacts = new ArrayList<Long>();
        for (long tick = 8 + delay; tick <= due + weapon.interval(); tick++) {
            game.advanceProjectiles(tick, this);
            assertEquals(tick == due, game.fireWeapon(moved, tick, this));
            assertTrue(game.projectiles().size() <= 1);
            if (shots.size() > impacts.size()) impacts.add(tick);
        }
        assertEquals(2, impacts.size());
        assertEquals(placed - 1 + weapon.interval(), impacts.getLast() - impacts.getFirst());
        for (var hit : shots) assertEquals(List.of(mobs.get(first)), hit.hits());
    }

    @ParameterizedTest
    @CsvSource({"TURRET,0,0", "TURRET,5,0", "TURRET,5,40", "TURRET,100,40",
            "LAUNCHER,0,0", "LAUNCHER,5,0", "LAUNCHER,5,40", "LAUNCHER,100,40"})
    void aCompletedReloadStaysReadyAfterAClockRewind(Weapon.Kind kind, int rewind, int delay) {
        prepare(kind, GearRarity.LEGENDARY, 2);
        mobs.put(first, new Weapon.Target(first, 4.5, 70.5, 1.5));
        assertTrue(siege.fireWeapon(gun, 100, this));
        var weapon = siege.weaponAt(gun).orElseThrow();
        long due = weapon.readyAt();
        for (long tick = 101; tick <= due; tick++) siege.advanceProjectiles(tick, this);
        assertTrue(siege.projectiles().isEmpty());
        var waiting = new Cell(0, 70, 2);
        assertTrue(siege.installWeapon(player, waiting, kind, weapon.rarity(), due, () -> true));
        assertEquals(1, siege.loadWeapon(player, waiting, kind, 1));
        long time = due - rewind;
        var game = resumeAfterDelay(kind, time, delay);
        assertTrue(game.fireWeapon(gun, time + delay + 1, this));
        for (long step = 1; step <= weapon.interval(); step++) {
            long tick = time + delay + step;
            game.advanceProjectiles(tick, this);
            assertEquals(step == weapon.interval(), game.fireWeapon(waiting, tick, this));
        }
    }

    @ParameterizedTest
    @CsvSource({"TURRET,0", "TURRET,1", "TURRET,40", "LAUNCHER,0", "LAUNCHER,1", "LAUNCHER,40"})
    void rewindingTheWorldClockPreservesTheLongerWaitThroughLoading(Weapon.Kind kind, int delay) {
        prepare(kind, GearRarity.LEGENDARY, 2);
        var weapon = siege.weaponAt(gun).orElseThrow();
        mobs.put(first, new Weapon.Target(first, .5 + weapon.range(), 70.5, .5));
        assertTrue(siege.fireWeapon(gun, 100, this));
        for (long tick = 101; tick <= 105; tick++) assertTrue(siege.advanceProjectiles(tick, this));
        var game = resumeAfterDelay(kind, 100, delay);
        long due = 100 + delay + weapon.interval();
        for (long tick = 101 + delay; tick <= due; tick++) {
            game.advanceProjectiles(tick, this);
            assertEquals(tick == due, game.fireWeapon(gun, tick, this));
        }
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void noActiveShotIsNeededToProtectThePlacementInterval(Weapon.Kind kind) {
        prepare(kind, GearRarity.LEGENDARY, 1);
        var other = new Cell(0, 70, 2);
        mobs.put(first, new Weapon.Target(first, 4.5, 70.5, 1.5));
        assertTrue(siege.installWeapon(player, other, kind, GearRarity.LEGENDARY, 100, () -> true));
        assertEquals(1, siege.loadWeapon(player, other, kind, 1));
        var game = resumeAfterDelay(kind, 100, 40);
        int interval = game.weaponAt(other).orElseThrow().interval();
        for (long tick = 141; tick <= 140 + interval; tick++) {
            game.advanceProjectiles(tick, this);
            if (tick == 141) assertTrue(game.fireWeapon(gun, tick, this));
            assertEquals(tick == 140 + interval, game.fireWeapon(other, tick, this));
        }
    }

    private Siege resumeAfterDelay(Weapon.Kind kind, long time, int delay) {
        assertTrue(siege.pauseIfNeeded(List.of()));
        var data = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES, time);
        assertTrue(data.siege().resume(player.id(), siege.battleId(), List.of(player)));
        for (long tick = time + 1; tick <= time + delay; tick++) {
            assertFalse(WeaponFire.beginTick(data, tick, this, (x, z) -> false, cell -> kind));
            if (tick == time + 2) data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES, tick);
        }
        assertTrue(WeaponFire.beginTick(data, time + delay + 1, this, (x, z) -> true, cell -> kind));
        return data.siege();
    }

    @ParameterizedTest
    @CsvSource({"TURRET,1,2", "TURRET,2,1", "LAUNCHER,1,2", "LAUNCHER,2,1"})
    void touchingAnEdgeStopsBothMirroredPaths(Weapon.Kind kind, int x, int z) {
        fire(kind, 5.5, 5.5);
        wall = new BlockPos(x, 70, z);
        var hit = result();
        assertTrue(hit.blocked());
        assertTrue(hit.hits().isEmpty());
        assertEquals(new Projectile.Point(2, 70.5, 2), hit.point());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void onlyTheFiringWeaponCanBeSkippedAtTheOrigin(Weapon.Kind kind) {
        fire(kind, 5.5, .5);
        siege.dismantleWeapon(player, gun, kind, false, () -> true).orElseThrow();
        wall = SiegeData.pos(gun);
        var hit = result();
        assertTrue(hit.blocked());
        assertTrue(hit.hits().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void aReinstalledWeaponAtTheSamePositionIsAlsoANewObstacle(Weapon.Kind kind) {
        fire(kind, 5.5, .5);
        siege.dismantleWeapon(player, gun, kind, false, () -> true).orElseThrow();
        assertTrue(siege.installWeapon(player, gun, kind, GearRarity.COMMON, 1, () -> true));
        wall = SiegeData.pos(gun);
        assertTrue(result().blocked());
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void theLoadedBlockIsCheckedBeforeTheShotLeavesTheOrigin(Weapon.Kind kind) {
        fire(kind, 5.5, .5);
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var loaded = SiegeData.load(saved, ZOMBIES, 1);
        var actual = kind == Weapon.Kind.TURRET ? Weapon.Kind.LAUNCHER : Weapon.Kind.TURRET;
        wall = SiegeData.pos(gun);
        assertTrue(WeaponFire.beginTick(loaded, 2, this, (x, z) -> true, cell -> actual));
        assertTrue(loaded.siege().projectiles().isEmpty());
        assertTrue(loaded.siege().weaponAt(gun).isEmpty());
        assertEquals(1, shots.size());
        assertTrue(shots.getFirst().blocked());
        assertEquals(Projectile.Point.center(gun), shots.getFirst().point());
    }

    @ParameterizedTest
    @CsvSource({"TURRET,true", "TURRET,false", "LAUNCHER,true", "LAUNCHER,false"})
    void simultaneousContactsAtTheStartOfANewStep(Weapon.Kind kind, boolean blocked) {
        fire(kind, 3.5, .5);
        long tick = flyTo(2.5, .5);
        mobs.put(first, new Weapon.Target(first, 2.8, 70.5, .5));
        mobs.put(second, new Weapon.Target(second, 2.4, 70.5, .5));
        if (blocked) {
            wall = new BlockPos(2, 70, 0);
            minX = .5;
        }
        ProjectileTest.land(siege, tick, this);
        var hit = shots.getFirst();
        assertEquals(blocked, hit.blocked());
        assertEquals(2.5, hit.point().x());
        if (!blocked) assertEquals(first, hit.hits().getFirst().id());
    }

    @ParameterizedTest
    @CsvSource({"TURRET,true,0", "TURRET,false,0", "LAUNCHER,true,0", "LAUNCHER,false,0",
            "TURRET,true,2", "TURRET,false,2", "LAUNCHER,true,2", "LAUNCHER,false,2"})
    void aNewBodyEndingAtTheStartOfTheStepCountsToo(Weapon.Kind kind, boolean blocked, int travelled) {
        fire(kind, 6.5, .5);
        double x = travelled + .5;
        long tick = flyTo(x, .5);
        if (blocked) {
            if (travelled == 0) siege.dismantleWeapon(player, gun, kind, false, () -> true).orElseThrow();
            wall = new BlockPos(travelled, 70, 0);
            maxX = .5;
        } else {
            mobs.put(first, new Weapon.Target(first, x - .25, 70.5, .5, .25, .9, .3));
        }
        mobs.put(second, new Weapon.Target(second, x + .25, 70.5, .5, .25, .9, .3));
        assertTrue(siege.advanceProjectiles(tick + 1, this));
        var hit = shots.getFirst();
        assertEquals(x, hit.point().x());
        assertEquals(blocked, hit.blocked());
        if (!blocked) assertEquals(first, hit.hits().getFirst().id());
    }

    @ParameterizedTest
    @CsvSource({"1,1", "1,2", "2,1", "2,2"})
    void splashAlongAGridEdgeChecksAllFourAdjacentSlabs(int x, int z) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 6.5);
        mobs.put(first, new Weapon.Target(first, 2.7, 70.5, 2.7, .7, .45, .7));
        mobs.put(second, new Weapon.Target(second, 2, 72.5, 2));
        wall = new BlockPos(x, 71, z);
        height = .5;
        var hit = result();
        assertEquals(new Projectile.Point(2, 70.5, 2), hit.point());
        assertEquals(List.of(mobs.get(first)), hit.hits());
    }

    @Test
    void splashLeavesTheExitFaceOfANewWall() {
        fire(Weapon.Kind.LAUNCHER, 6.5, .5);
        long tick = flyTo(2.5, .5);
        wall = new BlockPos(2, 70, 0);
        maxX = .5;
        mobs.put(second, new Weapon.Target(second, 3.5, 70.5, .5));
        assertTrue(siege.advanceProjectiles(tick + 1, this));
        var shot = shots.getFirst();
        assertTrue(shot.blocked());
        assertEquals(2.5, shot.point().x());
        assertEquals(List.of(mobs.get(second)), shot.hits());
    }

    @ParameterizedTest
    @CsvSource({"1,2,2.5,3.5", "2,1,3.5,2.5"})
    void splashLeavesEitherExposedEdge(int x, int z, double targetX, double targetZ) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 6.5);
        wall = new BlockPos(x, 70, z);
        mobs.put(second, new Weapon.Target(second, targetX, 70.5, targetZ));
        var shot = result();
        assertTrue(shot.blocked());
        assertEquals(new Projectile.Point(2, 70.5, 2), shot.point());
        assertEquals(List.of(mobs.get(second)), shot.hits());
    }

    @ParameterizedTest
    @CsvSource({"1.3499999999999999,1", "1.35,1", "1.3500000000000003,2"})
    void splashFromABodyTouchesAnEdgeBeforeRounding(double targetZ, int count) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 2.5);
        mobs.put(first, new Weapon.Target(first, 1.6, 70.5, .76));
        mobs.put(second, new Weapon.Target(second, 3.05, 70.5, targetZ));
        wall = new BlockPos(2, 70, 0);
        var shot = result();
        // The ray from (1.3, 23/30) to (3.05, 1.35) passes through (2, 1).
        assertEquals(new Projectile.Point(1.3, 70.5, 23.0 / 30), shot.point());
        assertEquals(first, shot.hits().getFirst().id());
        assertEquals(count, shot.hits().size());
    }

    @ParameterizedTest
    @ValueSource(doubles = {.999, 1, 1.001})
    void splashCannotPassBetweenTwoTouchingBlocks(double z) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 2.5);
        wall = new BlockPos(2, 70, 0);
        neighbours = Set.of(wall.south());
        mobs.put(second, new Weapon.Target(second, 3.5, 70.5, z));
        var shot = result();
        assertTrue(shot.blocked());
        assertEquals(new Projectile.Point(2, 70.5, 1), shot.point());
        assertTrue(shot.hits().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"true,3.5,1,0", "false,3.5,1,1", "true,1.5,1.5,1"})
    void splashDistinguishesTheSeamOfFourBlocksFromTheirOutsideEdge(boolean closed, double x, double z, int count) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 72.5, 2.5);
        wall = new BlockPos(2, 70, 0);
        neighbours = closed ? Set.of(wall.south(), wall.above(), wall.south().above()) : Set.of(wall.above(), wall.south());
        mobs.put(second, new Weapon.Target(second, x, 71, z));
        var shot = result();
        assertTrue(shot.blocked());
        assertEquals(new Projectile.Point(2, 71, 1), shot.point());
        assertEquals(count, shot.hits().size());
    }

    @Test
    void splashCannotPassBetweenTwoBlocksAcrossTheZAxis() {
        fire(Weapon.Kind.LAUNCHER, 2.5, 6.5);
        wall = new BlockPos(0, 70, 2);
        neighbours = Set.of(wall.east());
        mobs.put(second, new Weapon.Target(second, 1, 70.5, 3.5));
        var shot = result();
        assertTrue(shot.blocked());
        assertEquals(new Projectile.Point(1, 70.5, 2), shot.point());
        assertTrue(shot.hits().isEmpty());
    }

    @Test
    void splashCannotPassAlongAHorizontalJoint() {
        fire(Weapon.Kind.LAUNCHER, 6.5, 72.5, .5);
        wall = new BlockPos(2, 70, 0);
        neighbours = Set.of(wall.above());
        mobs.put(second, new Weapon.Target(second, 3.5, 71, .5));
        var shot = result();
        assertTrue(shot.blocked());
        assertEquals(new Projectile.Point(2, 71, .5), shot.point());
        assertTrue(shot.hits().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"0.499,2", "0.5,1", "1,1"})
    void splashChecksTheTopOfAFenceMovedByAPiston(double offset, int count) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 72.5, .5);
        double half = .6f / 2;
        mobs.put(first, new Weapon.Target(first, 2 + half, 71, .5, half, .9, half));
        mobs.put(second, new Weapon.Target(second, 3.95, 71, .5));
        wall = new BlockPos(3, 69, 0);
        moving = Shapes.box(.375, 0, .375, .625, 1.5, .625).move(0, offset, 0);
        var shot = result();
        assertEquals(new Projectile.Point(2, 71, .5), shot.point());
        assertEquals(count, shot.hits().size());
    }

    @ParameterizedTest
    @CsvSource({"flight-v16-aim.snbt,0,0", "flight-v17.snbt,0,0", "flight-v17.snbt,40,0", "flight-v17.snbt,40,26"})
    void aSaveWithoutTheWeaponClockKeepsTheAimPointAndTheReload(String filename, int delay, int afterHit) throws Exception {
        try (var bytes = getClass().getResourceAsStream(filename)) {
            assertNotNull(bytes);
            var old = TagParser.parseTag(new String(bytes.readAllBytes(), StandardCharsets.UTF_8));
            var game = SiegeData.load(old, ZOMBIES, 2).siege();
            assertTrue(game.resume(player.id(), game.battleId(), List.of(player)));
            mobs.put(first, new Weapon.Target(first, 3.5, 70.5, .5));
            assertTrue(game.advanceProjectiles(3 + delay, this));
            var shot = shots.getFirst();
            assertEquals(Weapon.Kind.TURRET, shot.kind());
            assertEquals(3.2, shot.point().x());
            assertEquals(List.of(mobs.get(first)), shot.hits());
            long due = 1 + delay + afterHit + game.weaponAt(gun).orElseThrow().interval();
            for (long tick = 4 + delay + afterHit; tick <= due; tick++) {
                game.advanceProjectiles(tick, this);
                assertEquals(tick == due, game.fireWeapon(gun, tick, this));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = Weapon.Kind.class, names = {"TURRET", "LAUNCHER"})
    void anInstallationDuringLoadingWaitsAtMostOneIntervalAfterTheFieldReturns(Weapon.Kind kind) {
        prepare(kind, GearRarity.LEGENDARY, 2);
        mobs.put(first, new Weapon.Target(first, 4.5, 70.5, 1.5));
        assertTrue(siege.fireWeapon(gun, 1, this));
        var data = new SiegeData(siege);
        var other = new Cell(0, 70, 2);
        for (long tick = 2; tick < 42; tick++) {
            assertFalse(WeaponFire.beginTick(data, tick, this, (x, z) -> false, cell -> kind));
            if (tick == 30) {
                assertTrue(siege.installWeapon(player, other, kind, GearRarity.LEGENDARY, tick, () -> true));
                assertEquals(1, siege.loadWeapon(player, other, kind, 1));
            }
        }
        int interval = siege.weaponAt(gun).orElseThrow().interval();
        long due = 41 + interval;
        for (long tick = 42; tick <= due; tick++) {
            assertTrue(WeaponFire.beginTick(data, tick, this, (x, z) -> true, cell -> kind));
            assertEquals(tick == due, siege.fireWeapon(gun, tick, this));
            assertEquals(tick == due, siege.fireWeapon(other, tick, this));
        }
    }

    @ParameterizedTest
    @CsvSource({"TURRET,flight-v16-turret.snbt", "LAUNCHER,flight-v16-launcher.snbt"})
    void anEarlyV16SaveKeepsTheDiagonalRayAcrossTwoLoads(Weapon.Kind kind, String filename) throws Exception {
        // Independent snapshots from the da418f5 JAR, saved after one step.
        try (var bytes = getClass().getResourceAsStream(filename)) {
            assertNotNull(bytes);
            var old = TagParser.parseTag(new String(bytes.readAllBytes(), StandardCharsets.UTF_8));
            var data = SiegeData.load(old, ZOMBIES, 2);
            var game = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES, 2).siege();
            assertTrue(game.resume(player.id(), game.battleId(), List.of(player)));
            mobs.put(first, new Weapon.Target(first, 5.5, 70.5, 15.5));
            wall = new BlockPos(2, 70, 11);
            ProjectileTest.land(game, 2, this);
            var shot = shots.getFirst();
            assertEquals(kind, shot.kind());
            assertTrue(shot.blocked());
            assertEquals(new Projectile.Point(2, 70.5, 12), shot.point());
            assertTrue(shot.hits().isEmpty());
        }
    }

    @ParameterizedTest
    @CsvSource({"TURRET,0", "LAUNCHER,0", "TURRET,30000", "LAUNCHER,30000",
            "TURRET,-1000000", "LAUNCHER,-1000000"})
    void theRangeLimitDoesNotMoveWhenTheBattleIsFarFromSpawn(Weapon.Kind kind, int offset) {
        var source = new Cell(0, 70, offset);
        for (boolean block : List.of(false, true)) {
            wall = null;
            mobs.clear();
            shots.clear();
            var game = new Siege(ZOMBIES, Siege.View.preparation(new Cell(-4, 70, offset), 1000, wave));
            assertTrue(game.installWeapon(player, source, kind, GearRarity.COMMON, 0, () -> true));
            assertEquals(1, game.loadWeapon(player, source, kind, 1));
            assertTrue(game.advance(wave.preparationTicks(), List.of(player)));
            var ids = List.of(first, second).iterator();
            assertTrue(game.deploy(group -> ids.next()));
            mobs.put(first, new Weapon.Target(first, 5.3, 70.5, offset + 6.9));
            assertTrue(game.fireWeapon(source, 1, this));
            mobs.clear();
            int range = game.weaponAt(source).orElseThrow().range();
            double x = .5 + range * 3 / 5d;
            double z = offset + (.5 + range * 4 / 5d);
            if (block) {
                wall = BlockPos.containing(x, 70, z);
                minX = x - wall.getX();
            } else mobs.put(second, new Weapon.Target(second, x + .3, 70.5, z));
            ProjectileTest.land(game, 1, this);
            var shot = shots.getFirst();
            assertEquals(block, shot.blocked());
            if (!block) assertEquals(List.of(mobs.get(second)), shot.hits());
            assertEquals(new Projectile.Point(x, 70.5, z), shot.point());
        }
    }

    @ParameterizedTest
    @CsvSource({"TURRET,true", "TURRET,false", "LAUNCHER,true", "LAUNCHER,false"})
    void simultaneousContactsOnASlopePreferAWallThenTheLowerUuid(Weapon.Kind kind, boolean block) {
        fire(kind, 6.5, 2.5);
        mobs.put(second, new Weapon.Target(second, 1.7, 70.5, 1.3));
        if (block) wall = new BlockPos(2, 70, 1);
        else mobs.put(first, new Weapon.Target(first, new Projectile.Point(2.3, 70.5, 1),
                new Projectile.Point(2, 69.6, .7), new Projectile.Point(2.6, 71.4, 1.3)));
        var hit = result();
        assertEquals(block, hit.blocked());
        assertEquals(new Projectile.Point(2, 70.5, 1), hit.point());
        if (!block) assertEquals(first, hit.hits().getFirst().id());
    }

    @ParameterizedTest
    @CsvSource({"0.4,true", "0.4000000000000001,true", "0.39999999999999997,false"})
    void splashAtTheEdgeUsesTheActualPlaneOfTheWall(double x, boolean hurt) {
        fire(Weapon.Kind.LAUNCHER, 3.5, 4.5);
        mobs.put(second, new Weapon.Target(second, x, 70.5, 1.3));
        wall = new BlockPos(2, 70, 2);
        var hit = result();
        assertTrue(hit.blocked());
        assertEquals(new Projectile.Point(2, 70.5, 2.5), hit.point());
        assertEquals(hurt ? List.of(mobs.get(second)) : List.of(), hit.hits());
    }

    @ParameterizedTest
    @CsvSource({"1.2999999999999983,false", "1.2999999999999985,true", "1.2999999999999987,true"})
    void theSplashBoundaryIsMeasuredBeforeRoundingForDisplay(double z, boolean hurt) {
        fire(Weapon.Kind.LAUNCHER, 3.5, 4.499999999999997);
        mobs.put(second, new Weapon.Target(second, .4, 70.5, z));
        wall = new BlockPos(2, 70, 2);
        assertEquals(hurt ? List.of(mobs.get(second)) : List.of(), result().hits());
    }

    @ParameterizedTest
    @CsvSource({"4.699,2", "4.7,2", "4.701,1"})
    void splashAtTheStartOfAStepUsesTheDistanceAlreadyTravelled(double x, int count) {
        fire(Weapon.Kind.LAUNCHER, 6.5, 8.5);
        long tick = flyTo(3.5, 4.5);
        mobs.put(first, new Weapon.Target(first, 3.5, 70.5, 4.5));
        mobs.put(second, new Weapon.Target(second, x, 70.5, 6.1));
        assertTrue(siege.advanceProjectiles(tick + 1, this));
        assertEquals(new Projectile.Point(3.5, 70.5, 4.5), shots.getFirst().point());
        assertEquals(count, shots.getFirst().hits().size());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void sideTargetsAtTheFaceOfTheWallAreExposed(int sign) {
        fire(Weapon.Kind.LAUNCHER, .5 + 9 * sign, .5);
        wall = new BlockPos(6 * sign, 70, 0);
        mobs.put(second, new Weapon.Target(second, .5 + 5.5 * sign, 70.5, 1.5));
        assertEquals(List.of(mobs.get(second)), result().hits());
    }
}
