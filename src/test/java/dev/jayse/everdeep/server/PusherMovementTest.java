package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Pusher;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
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
        var positions = new HashMap<UUID, Vec3>();
        positions.put(first, start);
        var field = new Pusher.Field() {
            List<VoxelShape> walls = List.of(Shapes.block().move(3 * x, 71, 3 * z));
            @Override public Weapon.Target target(UUID id) {
                var feet = positions.get(id);
                return feet == null ? null : new Weapon.Target(id, feet.x, feet.y + .9, feet.z);
            }
            @Override public Wave.Rank rank(UUID id) { return Wave.Rank.REGULAR; }
            @Override public boolean push(UUID id, double dx, double dz) {
                var feet = positions.get(id);
                var body = new WeaponFire.PushedBody(box(feet), () -> positions.get(id), () -> {},
                        (a, b, c) -> positions.put(id, new Vec3(a, b, c)));
                return body.move(dx, dz, walls);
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
        var tracked = positions.get(first);
        assertTrackedPosition(siege.view().orElseThrow(), one.id(), two.id(), start, tracked, end);
        positions.put(second, start);
        var weapon = siege.weaponAt(gun).orElseThrow();
        int next = 1 + weapon.interval();
        for (int tick = 2; tick < next; tick++) {
            siege.advanceProjectiles(tick, projectiles);
            assertFalse(siege.pushWeapon(gun, face, tick, field));
        }
        assertEquals(start, positions.get(second));
        assertEquals(tracked, positions.get(first));
        double beyond = 2 + weapon.pushDistance();
        field.walls = List.of(Shapes.block().move(beyond * x, 70, beyond * z));
        siege.advanceProjectiles(next, projectiles);
        assertTrue(siege.pushWeapon(gun, face, next, field));
        assertEquals(weapon.pushDistance(), positions.get(second).distanceTo(start), 1e-8);
        assertEquals(tracked, positions.get(first));
    }

    static void assertTrackedPosition(Siege.View view, UUID first, UUID second, Vec3 start, Vec3 tracked, Vec3 end) {
        var observers = Map.of(first, new VecDeltaCodec(), second, new VecDeltaCodec());
        observers.values().forEach(client -> client.setBase(start));
        assertEquals(0, tracked.distanceTo(end), 1e-8);
        var server = new VecDeltaCodec();
        server.setBase(start);
        var update = new ClientboundMoveEntityPacket.Pos(1, (short) server.encodeX(tracked),
                (short) server.encodeY(tracked), (short) server.encodeZ(tracked), true);
        for (var defender : view.defenders()) {
            var client = observers.get(defender);
            assertNotNull(client);
            var received = client.decode(update.getXa(), update.getYa(), update.getZa());
            assertEquals(0, received.distanceTo(end), 1.0 / 4096);
        }
        assertEquals(observers.keySet(), view.defenders());
    }

    private static AABB box(Vec3 feet) {
        return new AABB(feet.x - .3, feet.y, feet.z - .3, feet.x + .3, feet.y + 1.8, feet.z + .3);
    }

    @Test
    void anUnchangedTrackedPositionIsNotASuccessfulPush() {
        var start = new Vec3(1.3, 70, .5);
        var body = new WeaponFire.PushedBody(box(start), () -> start, () -> {}, (x, y, z) -> {});
        assertFalse(body.move(3, 0, List.of()));
    }

    @Test
    void aTargetAlreadyAgainstAThinBarrierDoesNotMove() {
        var start = new Vec3(1.3, 70, .5);
        var body = new WeaponFire.PushedBody(box(start), () -> start, () -> fail(), (x, y, z) -> fail());
        var door = Shapes.box(1.6, 70, 0, 1.7875, 71, 1);
        assertFalse(body.move(3, 0, List.of(door)));
    }
}
