package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class BreachTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell wall = new Cell(-4, 70, 6);
    private final List<UUID> enemies = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {}),
            new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, ignored -> {}));
    private final Wave wave = Wave.announce(1, 2, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));

    @BeforeEach
    void start() {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> {
            var id = new UUID(2, enemies.size() + 1);
            enemies.add(id);
            return id;
        }));
    }

    private List<Breach.Blow> attackers(int count) {
        return enemies.stream().limit(count).map(id -> new Breach.Blow(id, wall)).toList();
    }

    @ParameterizedTest
    @CsvSource({"30,3,0", "40,3,10", "40,4,0"})
    void ordinaryAttackersAddTheirFullDamageWithoutDroppingOre(int initial, int count, int left) {
        var ore = Breach.Block.of("minecraft:iron_ore", 3);
        var world = new Wall(ore);
        siege.breach(0, attackers((ore.strength() - initial) / 5), world);
        assertEquals(initial, siege.remaining(wall, ore));
        siege.breach(20, attackers(count), world);
        assertEquals(initial - 5 * count, siege.remaining(wall, ore));
        assertTrue(world.left.getLast() >= 0);
        siege.breach(40, attackers(count), world);
        if (left == 0) {
            assertNull(world.block);
            assertEquals(1, world.openings);
            assertEquals(-1, world.left.getLast());
        } else {
            assertEquals(ore, world.block);
            assertEquals(left, siege.remaining(wall, ore));
            assertEquals(0, world.openings);
        }
        assertEquals(world.left, world.right);
    }

    @Test
    void removingAndRebuildingWithTheSameMaterialDiscardsAllEarlierDamage() {
        var ore = Breach.Block.of("minecraft:iron_ore", 3);
        var world = new Wall(ore);
        assertTrue(siege.breach(20, attackers(8), world));
        assertEquals(20, siege.remaining(wall, ore));
        assertTrue(siege.replaced(wall, world));
        assertFalse(siege.replaced(wall, world));
        assertEquals(-1, world.left.getLast());
        assertEquals(60, siege.remaining(wall, ore));
        assertTrue(siege.breach(40, attackers(8), world));
        assertEquals(20, siege.remaining(wall, ore));
        world.block = Breach.Block.of("minecraft:obsidian", 50);
        assertTrue(siege.breach(60, attackers(8), world));
        assertEquals(160, siege.remaining(wall, world.block));
        assertEquals(world.left, world.right);
        assertEquals(0, world.openings);
    }

    @Test
    void aBlowCanOnlyBeSpentOnceByAnActiveEnemy() {
        var stone = Breach.Block.of("minecraft:stone", 1.5F);
        var world = new Wall(stone);
        var hit = attackers(1).getFirst();
        var dead = enemies.get(1);
        assertTrue(siege.enemyDied(dead, team));
        var attempts = List.of(hit, hit, new Breach.Blow(new UUID(5, 6), wall), new Breach.Blow(dead, wall),
                new Breach.Blow(enemies.get(2), core));
        assertTrue(siege.breach(20, attempts, world));
        assertFalse(siege.breach(39, attempts, world));
        assertEquals(25, siege.remaining(wall, stone));
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.breach(40, attempts, world));
        assertTrue(siege.resume(team.getFirst().id(), siege.battleId(), team));
        assertTrue(siege.breach(40, attempts, world));
        assertEquals(20, siege.remaining(wall, stone));
        assertEquals(2, world.left.size());
    }

    @Test
    void hardnessRoundsUpWithAnObsidianExceptionAndBedrockIsImmune() {
        assertEquals(1, Breach.Block.of("minecraft:glass", 0).strength());
        assertEquals(7, Breach.Block.of("custom:panel", 0.31F).strength());
        assertEquals(6, Breach.Block.of("minecraft:glass", 0.3F).strength());
        assertEquals(200, Breach.Block.of("minecraft:obsidian", 50).strength());
        var world = new Wall(Breach.Block.of("minecraft:bedrock", -1));
        assertFalse(siege.breach(20, attackers(12), world));
        assertTrue(world.left.isEmpty());
        assertEquals(0, world.openings);
    }

    @Test
    void fourZombiesInTwoRowsCanActuallyReachTheSameBlock() {
        var world = new Wall(Breach.Block.of("minecraft:iron_ore", 3));
        var hits = new ArrayList<Breach.Blow>();
        for (int i = 0; i < 4; i++) {
            double x = i % 2 == 0 ? -3.85 : -3.15;
            var attacker = new Assault(enemies.get(i), x, 70, 7.5 + (i / 2) * 0.7);
            var aim = siege.aim(20, attacker, List.of()).orElseThrow();
            var blow = aim.obstacle(0.6, 1.95, (fromX, y, fromZ, toX, toZ) -> {
                if (y >= 71 || fromZ < 7 || toZ > 7) return null;
                double contactX = fromX + (toX - fromX) * (7 - fromZ) / (toZ - fromZ);
                return contactX >= -4 && contactX < -3 ? wall : null;
            }, world).orElseThrow();
            hits.add(blow);
        }
        assertTrue(siege.breach(20, hits, world));
        assertEquals(40, siege.remaining(wall, world.block));
    }

    @Test
    void onlyObstaclesInTheBodyPathTowardsTheCoreAreTargets() {
        var world = new Wall(Breach.Block.of("minecraft:iron_ore", 3));
        var mob = new Assault(enemies.getFirst(), -3.5, 70, 9.01);
        var aim = siege.aim(20, mob, List.of()).orElseThrow();
        assertTrue(aim.obstacle(0.6, 1.95, (x, y, z, endX, endZ) -> {
            assertEquals(z - 2, endZ, 1e-6);
            assertTrue(y > 70 && y < 71.95);
            return endZ <= 7 ? wall : null;
        }, world).isEmpty());
        var overhead = new Cell(-4, 71, 8);
        assertEquals(overhead, aim.obstacle(0.6, 1.95,
                (x, y, z, endX, endZ) -> y >= 71 ? overhead : null, world).orElseThrow().part());
        var defender = new Assault.Defender(team.getFirst().id(), -3, 70, 10, true, true, false, false);
        assertTrue(siege.aim(20, mob, List.of(defender)).orElseThrow()
                .obstacle(0.6, 1.95, (x, y, z, endX, endZ) -> fail(), world).isEmpty());
        world.block = Breach.Block.of("minecraft:bedrock", -1);
        assertTrue(aim.obstacle(0.6, 1.95, (x, y, z, endX, endZ) -> overhead, world).isEmpty());
    }

    static final class Wall implements Breach.World {
        private Breach.Block block;
        private int openings;
        private final List<Integer> left = new ArrayList<>();
        private final List<Integer> right = new ArrayList<>();

        Wall(Breach.Block block) {
            this.block = block;
        }

        public Breach.Block block(Cell pos) {
            return block;
        }

        public void cracks(Cell pos, int stage) {
            left.add(stage);
            right.add(stage);
        }

        public boolean removeWithoutDrops(Cell pos) {
            assertNotNull(block);
            openings++;
            block = null;
            return true;
        }
    }
}
