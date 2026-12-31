package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
        assertEquals(initial - 5 * count, world.updates.getLast().remaining());
        siege.breach(40, attackers(count), world);
        if (left == 0) {
            assertNull(world.block);
            assertEquals(1, world.openings);
            assertEquals(1, world.cleared);
        } else {
            assertEquals(ore, world.block);
            assertEquals(left, siege.remaining(wall, ore));
            assertEquals(0, world.openings);
        }
    }

    @Test
    void removingAndRebuildingWithTheSameMaterialDiscardsAllEarlierDamage() {
        var ore = Breach.Block.of("minecraft:iron_ore", 3);
        var world = new Wall(ore);
        assertTrue(siege.breach(20, attackers(8), world));
        assertEquals(20, siege.remaining(wall, ore));
        assertTrue(siege.replaced(wall, world));
        assertFalse(siege.replaced(wall, world));
        assertEquals(1, world.cleared);
        assertEquals(60, siege.remaining(wall, ore));
        assertTrue(siege.breach(40, attackers(8), world));
        assertEquals(20, siege.remaining(wall, ore));
        world.block = Breach.Block.of("minecraft:obsidian", 50);
        assertTrue(siege.breach(60, attackers(8), world));
        assertEquals(160, siege.remaining(wall, world.block));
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
        assertEquals(2, world.updates.size());
    }

    @Test
    void hardnessRoundsUpWithAnObsidianExceptionAndBedrockIsImmune() {
        assertEquals(1, Breach.Block.of("minecraft:glass", 0).strength());
        assertEquals(7, Breach.Block.of("custom:panel", 0.31F).strength());
        assertEquals(6, Breach.Block.of("minecraft:glass", 0.3F).strength());
        assertEquals(200, Breach.Block.of("minecraft:obsidian", 50).strength());
        var world = new Wall(Breach.Block.of("minecraft:bedrock", -1));
        assertFalse(siege.breach(20, attackers(12), world));
        assertTrue(world.updates.isEmpty());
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
            var blow = aim.obstacle(0.6, 1.95, (dx, dz) -> List.of(box(wall)), world).orElseThrow();
            hits.add(blow);
        }
        assertTrue(siege.breach(20, hits, world));
        assertEquals(40, siege.remaining(wall, world.block));
    }

    private static Breach.Shape box(Cell part) {
        return new Breach.Shape(part, part.x(), part.y(), part.z(), part.x() + 1, part.y() + 1, part.z() + 1);
    }

    @Test
    void aClosedTrapdoorAtChestHeightBlocksTheFullBodyOfAZombie() {
        var trapdoor = new Cell(-4, 71, 6);
        var mob = new Assault(enemies.getFirst(), -3.5, 70, 7.5);
        var aim = siege.aim(20, mob, List.of()).orElseThrow();
        var world = new Wall(Breach.Block.of("minecraft:oak_trapdoor", 3));
        var blow = aim.obstacle(0.6F, 1.95F, (dx, dz) -> List.of(
                new Breach.Shape(trapdoor, -4, 71, 6, -3, 71.1875, 7)), world);
        assertEquals(new Breach.Blow(mob.enemy(), trapdoor), blow.orElseThrow());
    }

    @Test
    void aCoreBelowTheHoleCannotHideTheRemainingUpperRow() {
        var upper = new Cell(-4, 71, 2);
        var mob = new Assault(enemies.getFirst(), -3.5, 70, 3.31);
        var aim = siege.aim(20, mob, List.of()).orElseThrow();
        assertEquals(Assault.Action.ADVANCE, aim.order(-3.5, 71.74, 3.31,
                part -> false, false, false).action());
        var world = new Wall(Breach.Block.of("minecraft:stone", 1.5F)) {
            public Breach.Block block(Cell pos) {
                return pos.equals(upper) ? super.block(pos) : null;
            }
        };
        var blow = aim.obstacle(0.6F, 1.95F, (dx, dz) -> List.of(
                box(new Cell(-4, 70, 1)), box(upper)), world);
        assertEquals(new Breach.Blow(mob.enemy(), upper), blow.orElseThrow());
    }

    @Test
    void onlyObstaclesInTheBodyPathTowardsTheCoreAreTargets() {
        var world = new Wall(Breach.Block.of("minecraft:iron_ore", 3));
        var mob = new Assault(enemies.getFirst(), -3.5, 70, 9.01);
        var aim = siege.aim(20, mob, List.of()).orElseThrow();
        assertTrue(aim.obstacle(0.6, 1.95, (dx, dz) -> {
            assertEquals(-2, dz, 1e-6);
            return List.of(box(wall), box(new Cell(-4, 69, 8)), box(new Cell(-4, 72, 8)));
        }, world).isEmpty());
        var overhead = new Cell(-4, 71, 8);
        assertEquals(overhead, aim.obstacle(0.6, 1.95,
                (dx, dz) -> List.of(box(overhead)), world).orElseThrow().part());
        var defender = new Assault.Defender(team.getFirst().id(), -3, 70, 10, true, true, false, false);
        assertTrue(siege.aim(20, mob, List.of(defender)).orElseThrow()
                .obstacle(0.6, 1.95, (dx, dz) -> fail(), world).isEmpty());
        world.block = Breach.Block.of("minecraft:bedrock", -1);
        assertTrue(aim.obstacle(0.6, 1.95, (dx, dz) -> List.of(box(overhead)), world).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyAFinishedBattleClearsDamage(boolean victory) {
        var ore = Breach.Block.of("minecraft:iron_ore", 3);
        assertTrue(siege.breach(20, attackers(1), new Wall(ore)));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(55, siege.remaining(wall, ore));
        if (victory) {
            for (var id : siege.view().orElseThrow().enemies()) assertTrue(siege.enemyDied(id, team));
        } else {
            for (var player : team) assertTrue(siege.defenderDied(player));
        }
        assertEquals(victory ? Siege.Outcome.VICTORY : Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertEquals(60, siege.remaining(wall, ore));
    }

    @Test
    void aDiagonalApproachIgnoresTheEmptyCornersAndStopsAtTheNearestSolidBlock() {
        var mob = new Assault(enemies.getFirst(), -1.5, 70, 2.5);
        var aim = siege.aim(20, mob, List.of()).orElseThrow();
        var side = new Cell(-4, 70, 2);
        var front = new Cell(-3, 70, 1);
        var behind = new Cell(-3, 70, 0);
        var world = new Wall(Breach.Block.of("minecraft:stone", 1.5F)) {
            public Breach.Block block(Cell pos) {
                if (pos.equals(front)) return Breach.Block.of("minecraft:bedrock", -1);
                return super.block(pos);
            }
        };
        assertTrue(aim.obstacle(0.6, 1.95, (dx, dz) -> List.of(box(side)), world).isEmpty());
        assertTrue(aim.obstacle(0.6, 1.95, (dx, dz) -> List.of(box(behind), box(front)), world).isEmpty());
        assertEquals(behind, aim.obstacle(0.6, 1.95,
                (dx, dz) -> List.of(box(side), box(behind)), world).orElseThrow().part());
    }

    @ParameterizedTest
    @CsvSource({"2,4", "8,14"})
    void aWideSpiderCannotStrikeBeyondTheFirstCollisionEvenIfTheNearCornerIsOutOfReach(int coreX, int coreZ) {
        var spider = new Assault(enemies.getFirst(), 0.35, 70, 0.90);
        var aim = new Assault.Aim(spider, new Cell(coreX, 70, coreZ), null);
        var bedrock = new Cell(0, 70, 3);
        var stone = new Cell(2, 70, 2);
        var world = new Wall(Breach.Block.of("minecraft:stone", 1.5F)) {
            public Breach.Block block(Cell pos) {
                if (pos.equals(bedrock)) return Breach.Block.of("minecraft:bedrock", -1);
                return super.block(pos);
            }
        };
        assertTrue(aim.obstacle(1.4, 0.9, (x, z) -> List.of(box(stone), box(bedrock)), world).isEmpty());
        assertEquals(stone, aim.obstacle(1.4, 0.9, (x, z) -> List.of(box(stone)), world).orElseThrow().part());
    }

    @Test
    void simultaneousContactsPreferTheCloserFormEvenAfterDirectionNormalization() {
        var golem = new Assault(enemies.getFirst(), -1.4609375, 70, -2.2109375);
        var aim = new Assault.Aim(golem, new Cell(5, 70, 11), null);
        var close = box(new Cell(0, 70, -1));
        var far = box(new Cell(-1, 70, 0));
        var world = new Wall(Breach.Block.of("minecraft:stone", 1.5F));
        for (var shapes : List.of(List.of(close, far), List.of(far, close))) {
            assertEquals(close.part(), aim.obstacle(1.375, 1.96875, (x, z) -> shapes, world).orElseThrow().part());
        }
    }

    static class Wall implements Breach.World {
        private Breach.Block block;
        private int openings;
        private final List<Breach.Damage> updates = new ArrayList<>();
        private int cleared;

        Wall(Breach.Block block) {
            this.block = block;
        }

        public Breach.Block block(Cell pos) {
            return block;
        }

        public void damaged(Cell pos, Breach.Damage damage) {
            updates.add(damage);
        }

        public void clearDamage(Cell pos) {
            cleared++;
        }

        public boolean removeWithoutDrops(Cell pos) {
            assertNotNull(block);
            openings++;
            block = null;
            return true;
        }
    }
}
