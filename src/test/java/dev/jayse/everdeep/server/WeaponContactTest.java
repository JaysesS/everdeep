package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Projectile;
import dev.jayse.everdeep.siege.ProjectileTest;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.Shapes;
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

    @Override public Weapon.Target target(UUID id) { return mobs.get(id); }
    @Override public Projectile.Contact obstruction(Cell origin, Projectile.Path path) {
        return WeaponFire.obstruction(p -> p.equals(wall) ? Shapes.block() : Shapes.empty(), origin, path);
    }
    @Override public void fly(Weapon.Kind kind, Projectile.Path path) {}
    @Override public void hit(Weapon.Shot shot) { shots.add(shot); }

    private void fire(Weapon.Kind kind, double x, double z) {
        assertTrue(siege.installWeapon(player, gun, kind, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(player, gun, kind, 1));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        var ids = List.of(first, second).iterator();
        assertTrue(siege.deploy(group -> ids.next()));
        mobs.put(first, new Weapon.Target(first, x, 70.5, z));
        assertTrue(siege.fireWeapon(gun, 1, this));
    }

    private Weapon.Shot result() {
        ProjectileTest.land(siege, 1, this);
        assertEquals(1, shots.size());
        return shots.getFirst();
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
    @EnumSource(Weapon.Kind.class)
    void onlyTheFiringWeaponCanBeSkippedAtTheOrigin(Weapon.Kind kind) {
        fire(kind, 5.5, .5);
        siege.dismantleWeapon(player, gun, kind, false, () -> true).orElseThrow();
        wall = SiegeData.pos(gun);
        var hit = result();
        assertTrue(hit.blocked());
        assertTrue(hit.hits().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(Weapon.Kind.class)
    void aReinstalledWeaponAtTheSamePositionIsAlsoANewObstacle(Weapon.Kind kind) {
        fire(kind, 5.5, .5);
        siege.dismantleWeapon(player, gun, kind, false, () -> true).orElseThrow();
        assertTrue(siege.installWeapon(player, gun, kind, GearRarity.COMMON, 1, () -> true));
        wall = SiegeData.pos(gun);
        assertTrue(result().blocked());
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
    @ValueSource(ints = {-1, 1})
    void sideTargetsAtTheFaceOfTheWallAreExposed(int sign) {
        fire(Weapon.Kind.LAUNCHER, .5 + 9 * sign, .5);
        wall = new BlockPos(6 * sign, 70, 0);
        mobs.put(second, new Weapon.Target(second, .5 + 5.5 * sign, 70.5, 1.5));
        assertEquals(List.of(mobs.get(second)), result().hits());
    }
}
