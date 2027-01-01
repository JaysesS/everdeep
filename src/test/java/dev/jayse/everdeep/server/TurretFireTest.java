package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Weapon;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class TurretFireTest {
    private final Cell gun = new Cell(-2, 70, 0);
    private final Weapon.Target target = new Weapon.Target(new UUID(2, 1), 3.5, 70.5, .5);

    @Test
    void theBarrelItselfDoesNotBlockTheShotButTheNextWallDoes() {
        var origin = SiegeData.pos(gun);
        var wall = new BlockPos(-1, 70, 0);
        assertTrue(WeaponFire.visible(pos -> origin.equals(pos) ? Shapes.block() : Shapes.empty(), gun, target));
        assertFalse(WeaponFire.visible(pos -> wall.equals(pos) ? Shapes.block() : Shapes.empty(), gun, target));
        var slab = Shapes.box(0, 0, 0, 1, .4, 1);
        assertTrue(WeaponFire.visible(pos -> wall.equals(pos) ? slab : Shapes.empty(), gun, target));
    }

    @Test
    void aFenceCanBlockTheRayInTheCellAboveButTheAirOverItsTopRemainsClear() {
        var launcher = new Cell(0, 71, 0);
        var fence = new BlockPos(3, 70, 0);
        var post = Shapes.box(6 / 16d, 0, 6 / 16d, 10 / 16d, 24 / 16d, 10 / 16d);
        var low = new Weapon.Target(target.id(), 6.5, 70.975, .5);
        var high = new Weapon.Target(target.id(), 6.5, 71.51, .5);
        assertFalse(WeaponFire.visible(pos -> fence.equals(pos) ? post : Shapes.empty(), launcher, low));
        assertTrue(WeaponFire.visible(pos -> fence.equals(pos) ? post : Shapes.empty(), launcher, high));
        var side = new BlockPos(3, 71, 1);
        var moving = Shapes.box(0, 0, -.75, 1, 1, .25);
        assertFalse(WeaponFire.visible(pos -> side.equals(pos) ? moving : Shapes.empty(), launcher, low));
    }

    @Test
    void splashStopsAtTheWallBetweenTheImpactAndTheSecondMob() {
        var other = new Weapon.Target(new UUID(2, 2), 3.5, 70.5, 2.5);
        var wall = new BlockPos(3, 70, 1);
        assertTrue(WeaponFire.exposed(pos -> Shapes.empty(), target, other));
        assertFalse(WeaponFire.exposed(pos -> wall.equals(pos) ? Shapes.block() : Shapes.empty(), target, other));
    }

    @Test
    void bothPlayersSeeTheTwoActualHealthValuesAndOneEmptyLauncher() {
        var other = new Weapon.Target(new UUID(2, 2), 3.5, 70.5, 2.5);
        var sheltered = new Weapon.Target(new UUID(2, 3), 3.5, 70.5, -1.5);
        var far = new Weapon.Target(new UUID(2, 4), 6.5, 70.5, .5);
        var ordinary = new Weapon.Target(new UUID(2, 5), 3, 70.5, .5);
        var core = new Cell(-6, 70, 0);
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var ally = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.LAUNCHER, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(ally, gun, Weapon.Kind.LAUNCHER, 1));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player, ally)));
        var ids = List.of(other.id(), sheltered.id(), target.id(), far.id()).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
        var playerInRange = new Weapon.Target(player.id(), 3.5, 71, .5);
        var mobs = List.of(target, other, sheltered, far, ordinary, playerInRange);
        var wall = new BlockPos(3, 70, -1);
        var one = new ArrayList<Component>();
        var two = new ArrayList<Component>();
        var names = List.of(Component.literal("A"), Component.literal("B"));
        var hp = new float[] {20, 15, 18, 19, 20, 20};
        var viewers = List.of(new WeaponFire.Viewer(new Vec3(3.5, 71, .5), one::add),
                new WeaponFire.Viewer(new Vec3(1, 70, 0), two::add));
        var field = new Weapon.Field() {
            public Weapon.Target target(UUID id) {
                return mobs.stream().filter(mob -> mob.id().equals(id)).findFirst().orElseThrow();
            }
            public boolean visible(Cell pos, Weapon.Target enemy) {
                return WeaponFire.visible(p -> wall.equals(p) ? Shapes.block() : Shapes.empty(), pos, enemy);
            }
            public boolean exposed(Weapon.Target impact, Weapon.Target enemy) {
                return WeaponFire.exposed(p -> wall.equals(p) ? Shapes.block() : Shapes.empty(), impact, enemy);
            }
            public void hit(Weapon.Shot shot) {
                WeaponFire.apply(shot, (id, amount) -> {
                    int i = mobs.indexOf(target(id));
                    hp[i] -= amount;
                    return new WeaponFire.Health(names.get(i), hp[i]);
                }, viewers);
            }
        };
        var before = siege.weaponAt(gun).orElseThrow();
        assertTrue(siege.fireWeapon(gun, 1, field));
        assertFalse(siege.fireWeapon(gun, 100, field));
        assertTrue(hp[0] < 20 && hp[1] < 15);
        assertArrayEquals(new float[]{18, 19, 20, 20}, java.util.Arrays.copyOfRange(hp, 2, hp.length));
        var group = Component.empty().append(Component.translatable("everdeep.launcher.hit", names.get(0), hp[0]))
                .append(", ").append(Component.translatable("everdeep.launcher.hit", names.get(1), hp[1]));
        var expected = Component.translatable("everdeep.launcher.shot", group,
                Component.translatable("everdeep.launcher.ammo", 0, Weapon.CAPACITY), before.range());
        assertEquals(List.of(expected), one);
        assertEquals(one, two);
    }

    @Test
    void bothNearbyViewersSeePostArmorHealthAndTheLastArrowButTheDistantViewerDoesNot() {
        var core = new Cell(-6, 70, 0);
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var ally = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
        assertTrue(siege.installWeapon(player, gun, Weapon.Kind.TURRET, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadWeapon(ally, gun, Weapon.Kind.TURRET, 1));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player, ally)));
        assertTrue(siege.deploy(group -> target.id()));
        var name = Component.literal("A");
        var one = new ArrayList<Component>();
        var two = new ArrayList<Component>();
        var center = Vec3.atCenterOf(SiegeData.pos(gun));
        var viewers = List.of(new WeaponFire.Viewer(center.add(1, 2, 0), one::add),
                new WeaponFire.Viewer(center.add(0, 32, 0), two::add),
                new WeaponFire.Viewer(center.add(-32.001, 0, 0), message -> fail()));
        var before = siege.weaponAt(gun).orElseThrow();
        var health = new float[] {20};
        var field = new Weapon.Field() {
            public Weapon.Target target(UUID id) { return id.equals(target.id()) ? target : null; }
            public boolean visible(Cell pos, Weapon.Target enemy) { return true; }
            public boolean exposed(Weapon.Target impact, Weapon.Target enemy) { return fail(); }
            public void hit(Weapon.Shot shot) {
                WeaponFire.apply(shot, (id, amount) -> {
                    assertEquals(target.id(), id);
                    return new WeaponFire.Health(name, health[0] -= amount * .875f);
                }, viewers);
            }
        };
        assertTrue(siege.fireWeapon(gun, 1, field));
        assertTrue(health[0] < 20);
        assertFalse(siege.fireWeapon(gun, 100, field));
        var expected = Component.translatable("everdeep.turret.shot", name, health[0],
                Component.translatable("everdeep.turret.ammo", 0, Weapon.CAPACITY), before.range());
        assertEquals(List.of(expected), one);
        assertEquals(one, two);
    }
}
