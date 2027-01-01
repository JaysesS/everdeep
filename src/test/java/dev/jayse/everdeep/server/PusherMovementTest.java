package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Pusher;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Weapon.Kind.PUSHER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PusherMovementTest {
    @ParameterizedTest
    @CsvSource({"EAST,1,0", "WEST,-1,0", "NORTH,0,-1", "SOUTH,0,1"})
    void bothDefendersObserveTheSameStopAtTheNearFaceOfTheWall(Wave.From face, int x, int z) {
        var core = new Cell(-4, 70, 0);
        var gun = new Cell(0, 70, 0);
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var first = new UUID(2, 1);
        var second = new UUID(2, 2);
        var start = new Vec3(.5 + .8 * x, 70, .5 + .8 * z);
        var end = new Vec3(.5 + 2.2 * x, 70, .5 + 2.2 * z);
        var left = new ArrayList<Vec3>();
        var right = new ArrayList<Vec3>();
        var field = new Pusher.Field() {
            UUID atGate = first;
            List<VoxelShape> walls = List.of(Shapes.block().move(3 * x, 71, 3 * z));
            @Override public Weapon.Target target(UUID id) {
                return id.equals(atGate) ? new Weapon.Target(id, start.x, 70.9, start.z) : null;
            }
            @Override public Wave.Rank rank(UUID id) { return Wave.Rank.REGULAR; }
            @Override public boolean push(UUID id, double dx, double dz) {
                var body = new AABB(start.x - .3, 70, start.z - .3, start.x + .3, 71.8, start.z + .3);
                return WeaponFire.push(body, start, dx, dz, walls, position -> {
                    left.add(position);
                    right.add(position);
                });
            }
        };
        assertTrue(siege.installWeapon(one, gun, PUSHER, GearRarity.COMMON, 0, () -> true));
        for (var hand : InteractionHand.values()) {
            assertFalse(WeaponBlock.load(siege, gun, PUSHER, two, hand, h -> fail(), (h, n) -> fail()));
        }
        assertTrue(siege.advance(wave.preparationTicks(), List.of(one, two)));
        var ids = List.of(first, second).iterator();
        assertTrue(siege.deploy(group -> ids.hasNext() ? ids.next() : null));
        var projectiles = mock(Weapon.Field.class);
        siege.advanceProjectiles(1, projectiles);
        assertTrue(siege.pushWeapon(gun, face, 1, field));
        field.atGate = second;
        for (int tick = 2; tick <= 50; tick++) {
            siege.advanceProjectiles(tick, projectiles);
            assertFalse(siege.pushWeapon(gun, face, tick, field));
        }
        assertEquals(1, left.size());
        assertEquals(0, left.getFirst().distanceTo(end), 1e-8);
        assertEquals(left, right);
        field.walls = List.of(Shapes.block().move(5 * x, 70, 5 * z));
        siege.advanceProjectiles(51, projectiles);
        assertTrue(siege.pushWeapon(gun, face, 51, field));
        assertEquals(3, left.getLast().distanceTo(start), 1e-8);
        assertEquals(left, right);
    }

    @Test
    void aTargetAlreadyAgainstAThinBarrierDoesNotMove() {
        var body = new AABB(1, 70, .2, 1.6, 71.8, .8);
        var door = Shapes.box(1.6, 70, 0, 1.7875, 71, 1);
        assertFalse(WeaponFire.push(body, new Vec3(1.3, 70, .5), 3, 0, List.of(door), pos -> fail()));
    }
}
