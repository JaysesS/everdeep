package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Turret;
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
    private final Turret.Target target = new Turret.Target(new UUID(2, 1), 3.5, 70.5, .5);

    @Test
    void theBarrelItselfDoesNotBlockTheShotButTheNextWallDoes() {
        var origin = SiegeData.pos(gun);
        var wall = new BlockPos(-1, 70, 0);
        assertTrue(TurretFire.visible(pos -> origin.equals(pos) ? Shapes.block() : Shapes.empty(), gun, target));
        assertFalse(TurretFire.visible(pos -> wall.equals(pos) ? Shapes.block() : Shapes.empty(), gun, target));
        var slab = Shapes.box(0, 0, 0, 1, .4, 1);
        assertTrue(TurretFire.visible(pos -> wall.equals(pos) ? slab : Shapes.empty(), gun, target));
    }

    @Test
    void aFenceCanBlockTheRayInTheCellAboveButTheAirOverItsTopRemainsClear() {
        var launcher = new Cell(0, 71, 0);
        var fence = new BlockPos(3, 70, 0);
        var post = Shapes.box(6 / 16d, 0, 6 / 16d, 10 / 16d, 24 / 16d, 10 / 16d);
        var low = new Turret.Target(target.id(), 6.5, 70.975, .5);
        var high = new Turret.Target(target.id(), 6.5, 71.51, .5);
        assertFalse(TurretFire.visible(pos -> fence.equals(pos) ? post : Shapes.empty(), launcher, low));
        assertTrue(TurretFire.visible(pos -> fence.equals(pos) ? post : Shapes.empty(), launcher, high));
        var side = new BlockPos(3, 71, 1);
        var moving = Shapes.box(0, 0, -.75, 1, 1, .25);
        assertFalse(TurretFire.visible(pos -> side.equals(pos) ? moving : Shapes.empty(), launcher, low));
    }

    @Test
    void bothNearbyViewersSeePostArmorHealthAndTheLastArrowButTheDistantViewerDoesNot() {
        var core = new Cell(-6, 70, 0);
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var ally = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
        assertTrue(siege.installTurret(player, gun, GearRarity.COMMON, 0, () -> true));
        assertEquals(1, siege.loadTurret(ally, gun, 1));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player, ally)));
        assertTrue(siege.deploy(group -> target.id()));
        var name = Component.literal("A");
        var one = new ArrayList<Component>();
        var two = new ArrayList<Component>();
        var center = Vec3.atCenterOf(SiegeData.pos(gun));
        var viewers = List.of(new TurretFire.Viewer(center.add(1, 2, 0), one::add),
                new TurretFire.Viewer(center.add(0, 32, 0), two::add),
                new TurretFire.Viewer(center.add(-32.001, 0, 0), message -> fail()));
        var before = siege.turretAt(gun).orElseThrow();
        var health = new float[] {20};
        var field = new Turret.Field() {
            public Turret.Target target(UUID id) { return id.equals(target.id()) ? target : null; }
            public boolean visible(Cell pos, Turret.Target enemy) { return true; }
            public void hit(Turret.Shot shot) {
                TurretFire.apply(shot, name, amount -> health[0] -= (float) amount * .875f, viewers);
            }
        };
        assertTrue(siege.fireTurret(gun, 1, field));
        assertTrue(health[0] < 20);
        assertFalse(siege.fireTurret(gun, 100, field));
        var expected = Component.translatable("everdeep.turret.shot", name, health[0],
                Component.translatable("everdeep.turret.ammo", 0, Turret.CAPACITY), before.range());
        assertEquals(List.of(expected), one);
        assertEquals(one, two);
    }
}
