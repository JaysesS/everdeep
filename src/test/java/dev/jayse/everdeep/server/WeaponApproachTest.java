package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Pusher;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class WeaponApproachTest {
    @ParameterizedTest
    @CsvSource({"COMMON,3,13", "UNCOMMON,3.5,16", "RARE,4,18", "EPIC,4.5,20", "LEGENDARY,5,22"})
    void scenario32FirstModelDelayAtTheSameCornerOnWaveForty(GearRarity rarity, double distance, int delay) {
        var open = new Walk().untilFirstStrike(null, 0);
        var defended = new Walk().untilFirstStrike(rarity, distance);
        assertEquals(56, open.inReach());
        assertEquals(delay, defended.inReach() - open.inReach());
        assertEquals(60, open.firstStrike());
        assertEquals(80, defended.firstStrike());
        assertEquals(0, open.pushes());
        assertEquals(1, defended.pushes());
    }

    private record Arrival(int inReach, int firstStrike, int pushes) {}

    // Same one-block turn in both trials. The pusher replaces the west wall at the corner.
    private static final class Walk implements Pusher.Field {
        private static final double SPEED = .23;
        private final Cell core = new Cell(1, 70, 7);
        private final Cell wall = new Cell(0, 70, 0);
        private final Cell turn = new Cell(1, 70, 0);
        private final Cell gate = new Cell(1, 70, 5);
        private final UUID zombie = new UUID(2, 2);
        private final Wave wave = Wave.announce(40, 2, core, ZOMBIES);
        private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        private final List<Participant.Notice> one = new ArrayList<>();
        private final List<Participant.Notice> two = new ArrayList<>();
        private final List<Participant> team = List.of(
                new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, one::add),
                new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, two::add));
        private Vec3 feet = new Vec3(10.5, 70, .5);
        private final ArrayList<Cell> path = new ArrayList<>();
        private int pushes;

        Arrival untilFirstStrike(GearRarity rarity, double expectedPush) {
            if (rarity != null) {
                assertTrue(siege.installWeapon(team.getFirst(), wall, Weapon.Kind.PUSHER, rarity, 0, () -> true));
            }
            assertTrue(siege.advance(wave.preparationTicks(), team));
            assertTrue(siege.deploy(group -> {
                var id = new UUID(2, siege.view().orElseThrow().deployed());
                if (id.equals(zombie)) assertEquals(Wave.Enemy.ZOMBIE, group.enemy());
                return id;
            }));
            var projectiles = mock(Weapon.Field.class);
            var ground = mock(Breach.World.class);
            int inReach = -1;
            for (int tick = 0; tick < 600; tick++) {
                siege.advanceProjectiles(tick, projectiles);
                var before = feet;
                if (siege.pushWeapon(wall, Wave.From.EAST, tick, this)) {
                    assertEquals(40, tick);
                    assertEquals(0, siege.weaponAt(wall).orElseThrow().ammo());
                    path.clear();
                    pushes++;
                }
                if (tick == 40) {
                    var corner = new Vec3(1.3, 70, .5);
                    assertEquals(0, before.distanceTo(corner), 1e-8);
                    PusherMovementTest.assertTrackedPosition(siege.view().orElseThrow(),
                            team.getFirst().id(), team.getLast().id(), before, feet, corner.add(expectedPush, 0, 0));
                }
                var eye = feet.add(0, 1.74, 0);
                var attack = new CoreAttack(zombie, eye.x, eye.y, eye.z, cell -> true);
                if (inReach < 0 && attack.nearestPart(core).isPresent()) inReach = tick;
                var walker = new Assault(zombie, feet.x, feet.y, feet.z);
                var aim = siege.aim(tick, walker, List.of());
                if (aim.isPresent()) {
                    var order = aim.get().order(eye.x, eye.y, eye.z, cell -> true, false, false);
                    if (order.action() == Assault.Action.HIT_CORE) {
                        var hits = siege.strikeCore(tick, List.of(order.attack()), team);
                        assertTrue(hits.containsKey(zombie));
                        assertEquals(995, one.getLast().view().health());
                        assertEquals(one, two);
                        return new Arrival(inReach, tick, pushes);
                    }
                    var steps = feet.x > 1.3 ? List.of(turn, gate) : List.of(gate);
                    var corridor = new Route(steps, List.of(), (feet.x - 1.3 + 5.5 - feet.z) / (20 * SPEED));
                    var options = new Route.Options(walker, List.of(corridor), Map.of(), cell -> true);
                    path.clear();
                    path.addAll(siege.routes(tick, List.of(options), ground).get(zombie).steps());
                }
                walkOneTick();
            }
            return fail("The open passage must remain traversable");
        }

        private void walkOneTick() {
            double remaining = SPEED;
            while (!path.isEmpty() && remaining > 0) {
                var next = path.getFirst();
                var point = new Vec3(next.x() + .3, next.y(), next.z() + .5);
                double distance = point.distanceTo(feet);
                if (distance > remaining) {
                    feet = feet.lerp(point, remaining / distance);
                    return;
                }
                path.removeFirst();
                feet = point;
                remaining -= distance;
            }
        }

        @Override public Weapon.Target target(UUID id) {
            return zombie.equals(id) ? new Weapon.Target(id, feet.x, feet.y + .975, feet.z, .3, .975, .3) : null;
        }
        @Override public Wave.Rank rank(UUID id) { return Wave.Rank.REGULAR; }

        @Override public boolean push(UUID id, double dx, double dz) {
            assertEquals(zombie, id);
            var box = new AABB(feet.x - .3, 70, feet.z - .3, feet.x + .3, 71.95, feet.z + .3);
            var body = new WeaponFire.PushedBody(box, () -> feet, () -> {}, (x, y, z) -> feet = new Vec3(x, y, z));
            return body.move(dx, dz, List.of());
        }
    }
}
