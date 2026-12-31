package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class BuilderTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell start = new Cell(0, 70, 10);
    private final Cell wall = new Cell(0, 70, 9);
    private final Wave wave = Wave.announce(6, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final UUID id = new UUID(2, 1);
    private final Assault walker = new Assault(id, 0.5, 70, 10.5);
    private final Map<Cell, Breach.Block> terrain = new HashMap<>();
    private final Breach.Block stone = new Breach.Block("test:stone", 80);
    private final Breach.World world = new Breach.World() {
        public Breach.Block block(Cell part) { return terrain.get(part); }
        public void damaged(Cell part, Breach.Damage damage) {}
        public void clearDamage(Cell part) {}
        public boolean removeWithoutDrops(Cell part) { return terrain.remove(part) != null; }
    };

    @BeforeEach
    void startWave() {
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> group.builder() ? id : null));
        assertEquals(id, siege.builder().orElseThrow().enemy());
    }

    private Route choose(Route... paths) {
        var choices = new Route.Options(walker, List.of(paths), Map.of(), cell -> true);
        return siege.routes(CoreAttack.INTERVAL, List.of(choices), world).get(id);
    }

    @Test
    void buildOnlyWhenFasterThanBothAlternativesIncludingConstructionTime() {
        terrain.put(wall, stone);
        var stair = new Route(List.of(new Cell(1, 71, 10), new Cell(1, 72, 9)), List.of(), 3,
                List.of(new Cell(1, 70, 10)));
        var around = new Route(List.of(new Cell(5, 70, 9)), List.of(), 5);
        var through = new Route(List.of(), List.of(wall), 2);
        assertEquals(stair, choose(stair, around, through));
        for (double seconds : List.of(2.0, 3.5, 4.0, 4.0 + 1e-12)) {
            var detour = new Route(around.steps(), List.of(), seconds);
            assertEquals(detour, choose(stair, detour, through));
        }
        terrain.put(wall, new Breach.Block("test:gate", 2 * Breach.DAMAGE));
        assertEquals(through, choose(around, stair, through));
        terrain.put(wall, new Breach.Block("test:leaves", Breach.DAMAGE));
        assertEquals(through, choose(stair, through, around));
    }

    private final Builder.Ground ground = new Builder.Ground() {
        public boolean support(Cell part) { return terrain.containsKey(part); }
        public boolean clear(Cell part) { return !terrain.containsKey(part); }
        public boolean replaceable(Cell part) { return clear(part); }
        public boolean place(Cell part) {
            return terrain.putIfAbsent(part, new Breach.Block(Builder.BLOCK_ID, 20)) == null;
        }
    };
    private final List<Cell> bridge = List.of(new Cell(0, 69, 9), new Cell(0, 69, 8), new Cell(0, 69, 7));
    private final Cell shore = new Cell(0, 69, 6);
    private final Approach moat = new Approach(walker, core, start, null, 2);

    private Route crossing(Approach approach) {
        return siege.builder().orElseThrow().plan(approach, ground).orElseThrow();
    }

    @Test
    void theFirstModelSpansThreeMissingBlocksAndStopsAtTheFirstBank() {
        terrain.put(new Cell(0, 69, 10), stone);
        terrain.put(new Cell(0, 69, 5), stone);
        assertTrue(siege.builder().orElseThrow().plan(moat, ground).isEmpty());
        terrain.put(shore, stone);
        var route = crossing(moat);
        assertEquals(bridge, route.construction());
        assertEquals(List.of(wall, new Cell(0, 70, 8), new Cell(0, 70, 7), new Cell(0, 70, 6)), route.steps());
        assertEquals(5, route.walkingSeconds());
        var ceiling = new Cell(0, 71, 8);
        terrain.put(ceiling, stone);
        assertTrue(siege.builder().orElseThrow().plan(moat, ground).isEmpty());
        terrain.remove(ceiling);
        terrain.put(bridge.get(1), stone);
        assertEquals(List.of(bridge.getFirst()), crossing(moat).construction());
        terrain.put(bridge.getFirst(), stone);
        assertTrue(siege.builder().orElseThrow().plan(moat, ground).isEmpty());
    }

    @Test
    void climbTheNearestWallWithoutPlacingInsideTheBuilderOrJumpingThroughACeiling() {
        terrain.put(new Cell(0, 69, 10), stone);
        var facing = new Approach(walker, core, start, wall, 2);
        for (int x = 0; x <= 2; x++) {
            for (int height = 0; height < 3; height++) terrain.put(new Cell(x, 70 + height, 9), stone);
        }
        var route = crossing(facing);
        assertEquals(List.of(new Cell(1, 70, 10), new Cell(2, 71, 10)), route.construction());
        assertEquals(List.of(new Cell(1, 71, 10), new Cell(2, 72, 10), new Cell(2, 73, 9)), route.steps());
        for (var blocked : List.of(new Cell(0, 72, 10), new Cell(1, 73, 10), new Cell(2, 74, 9))) {
            terrain.put(blocked, stone);
            assertTrue(siege.builder().orElseThrow().plan(facing, ground).isEmpty());
            terrain.remove(blocked);
        }
        terrain.remove(new Cell(2, 72, 9));
        assertTrue(siege.builder().orElseThrow().plan(facing, ground).isEmpty());
    }

    @Test
    void straightStairAlongTheOtherAxisReachesTheTop() {
        var near = new Cell(10, 70, 0);
        terrain.put(new Cell(10, 69, 0), stone);
        var high = new Cell(8, 71, 0);
        terrain.put(high, stone);
        terrain.put(new Cell(8, 70, 0), stone);
        var approach = new Approach(new Assault(id, 10.5, 70, 0.5), core, near, high, 2);
        assertEquals(List.of(new Cell(9, 70, 0)), crossing(approach).construction());
        assertEquals(List.of(new Cell(9, 71, 0), new Cell(8, 72, 0)), crossing(approach).steps());
    }

    @Test
    void theFirstModelSpendsSixBlocksInTwoCrossingsWithOneActionPerInterval() {
        terrain.put(new Cell(0, 69, 10), stone);
        terrain.put(shore, stone);
        var route = crossing(moat);
        var next = new Approach(new Assault(id, 0.5, 70, 6.5), core, new Cell(0, 70, 6), null, 2);
        terrain.put(new Cell(0, 69, 2), stone);
        var second = crossing(next);
        var before = siege.builder().orElseThrow();
        assertEquals(6, before.supply());
        long tick = CoreAttack.INTERVAL;
        terrain.put(bridge.getLast(), stone);
        assertFalse(siege.build(tick, moat, route, ground));
        terrain.remove(bridge.getLast());
        assertEquals(before, siege.builder().orElseThrow());
        assertTrue(siege.build(tick, moat, route, ground));
        assertEquals(3, siege.builder().orElseThrow().supply());
        assertFalse(siege.build(tick, next, second, ground));
        assertFalse(siege.breach(tick, List.of(new Breach.Blow(id, shore)), world));
        assertTrue(siege.build(tick + CoreAttack.INTERVAL, next, second, ground));
        assertEquals(0, siege.builder().orElseThrow().supply());
        var works = siege.view().orElseThrow().assets().builderWorks();
        assertEquals(6, works.size());
        for (var entry : works.entrySet()) assertEquals(entry.getValue(), terrain.get(entry.getKey()).id());
        for (var block : bridge) {
            terrain.remove(block);
            assertTrue(siege.replaced(block, world));
            assertFalse(siege.replaced(block, world));
        }
        assertTrue(siege.builder().orElseThrow().plan(moat, ground).isEmpty());
        assertFalse(siege.build(tick + 2L * CoreAttack.INTERVAL, moat, route, ground));
        assertEquals(Set.copyOf(second.construction()), siege.view().orElseThrow().assets().builderWorks().keySet());
    }

    @Test
    void compareAgainstTheRealWalkableDetourEvenWhenThereIsNoWallToBreak() {
        terrain.put(new Cell(0, 69, 10), stone);
        terrain.put(shore, stone);
        var path = new ArrayList<>(List.of(start, new Cell(1, 70, 9), new Cell(1, 70, 8),
                new Cell(1, 70, 7), new Cell(0, 70, 6)));
        var walk = new Approach.Ground() {
            public List<Cell> steps(Cell from) {
                int index = path.indexOf(from);
                return index == -1 || index + 1 == path.size() ? List.of() : List.of(path.get(index + 1));
            }
            public List<Cell> barriers(Cell from, Cell ahead) {
                assertNotEquals(start, from);
                return List.of();
            }
        };
        var route = crossing(moat);
        var options = moat.survey(walk, part -> true, Traps.NONE, route);
        var result = siege.routes(CoreAttack.INTERVAL, List.of(options), world).get(id);
        assertEquals(path.subList(1, path.size()), result.steps());
        assertTrue(result.construction().isEmpty());
        path.clear();
        options = moat.survey(walk, part -> true, Traps.NONE, route);
        assertEquals(route, siege.routes(CoreAttack.INTERVAL, List.of(options), world).get(id));
    }

    @ParameterizedTest
    @CsvSource({"1,9", "2,9", "3,9", "3,8", "3,7"})
    void aWeakGateNextToAnyRowOfTheDitchIsFasterToBreakThanBuilding(int width, int gateZ) {
        var gate = new Cell(1, 70, gateZ);
        terrain.put(gate, new Breach.Block("test:leaves", 1));
        terrain.put(new Cell(0, 69, 10), stone);
        terrain.put(new Cell(0, 69, 9 - width), stone);
        for (int z = 10; z >= 9 - width; z--) terrain.put(new Cell(1, 69, z), stone);
        var side = new Cell(1, 70, 10);
        var options = moat.survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) {
                if (from.equals(start)) return List.of(side);
                return from.z() > gateZ + 1 ? List.of(new Cell(1, 70, from.z() - 1)) : List.of();
            }
            public List<Cell> barriers(Cell from, Cell ahead) {
                return gate.equals(ahead) ? List.of(gate) : List.of();
            }
        }, part -> true, Traps.NONE, crossing(moat));
        var result = siege.routes(CoreAttack.INTERVAL, List.of(options), world).get(id);
        assertEquals(List.of(gate), result.obstacles());
        assertTrue(result.construction().isEmpty());
    }

    @Test
    void aPartnerBreakingTheGateAtTheBottomMakesDescendingFasterThanBuildingAboveIt() {
        var ally = new UUID(3, 5);
        assertTrue(siege.deploy(group -> siege.view().orElseThrow().enemies().contains(ally) ? null : ally));
        var bottom = new Cell(0, 68, 9);
        var gate = new Cell(0, 68, 8);
        for (var part : List.of(new Cell(0, 69, 10), new Cell(0, 67, 9), new Cell(0, 67, 8),
                new Cell(0, 68, 7), shore)) terrain.put(part, stone);
        terrain.put(gate, new Breach.Block("test:gate", 2 * Breach.DAMAGE));
        long tick = CoreAttack.INTERVAL;
        assertTrue(siege.breach(tick, List.of(new Breach.Blow(ally, gate)), world));
        var partner = new Assault(ally, 1.31, 68, 9.5);
        var attacking = new Route.Options(partner, List.of(new Route(List.of(), List.of(gate), 2)), Map.of(), c -> true);
        var way = new Approach(walker, core, start, null, 4.6);
        var bridgeRoute = crossing(way);
        var options = way.survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) { return from.equals(start) ? List.of(bottom) : List.of(); }
            public List<Cell> barriers(Cell from, Cell ahead) {
                return from.equals(bottom) && ahead.equals(gate) ? List.of(gate) : List.of();
            }
        }, part -> true, Traps.NONE, bridgeRoute);
        long now = tick + CoreAttack.INTERVAL;
        assertEquals(bridgeRoute, siege.routes(now, List.of(options), world).get(id));
        var together = siege.routes(now, List.of(options, attacking), world).get(id);
        assertEquals(List.of(bottom), together.steps());
        assertEquals(List.of(gate), together.obstacles());
        assertTrue(together.construction().isEmpty());
    }
}
