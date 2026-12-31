package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ApproachTest implements Approach.Ground, Breach.World {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell start = new Cell(0, 70, 9);
    private final Cell stone = new Cell(0, 70, 8);
    private final Cell gate = new Cell(1, 70, 8);
    private final Cell opening = new Cell(-4, 70, 8);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Assault walker = new Assault(new UUID(2, 1), 0.5, 70, 9.5);
    private final Map<Cell, Breach.Block> terrain = new HashMap<>();

    @BeforeEach
    void startWave() {
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        siege.advance(wave.preparationTicks(), List.of(player));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        for (int x = -4; x <= 1; x++) terrain.put(new Cell(x, 70, 8), new Breach.Block("test:stone", 80));
        terrain.put(gate, new Breach.Block("test:gate", 30));
    }

    public List<Cell> steps(Cell from) {
        var cells = new ArrayList<Cell>();
        if (from.z() == 9) {
            if (from.x() < 1) cells.add(new Cell(from.x() + 1, 70, 9));
            if (from.x() > -4) cells.add(new Cell(from.x() - 1, 70, 9));
        }
        var ahead = new Cell(from.x(), 70, from.z() - 1);
        if (!terrain.containsKey(ahead) && ahead.z() >= 0) cells.add(ahead);
        return cells;
    }

    public List<Cell> barriers(Cell from, Cell ahead) {
        return terrain.containsKey(ahead) ? List.of(ahead) : List.of();
    }

    public Breach.Block block(Cell part) { return terrain.get(part); }
    public void damaged(Cell part, Breach.Damage damage) { fail(); }
    public void clearDamage(Cell part) { fail(); }
    public boolean removeWithoutDrops(Cell part) { return fail(); }

    private Route choice(double speed, boolean scout) {
        var routes = new ArrayList<Route.Options>();
        routes.add(new Approach(walker, core, start, stone, speed).survey(this, cell -> false));
        if (scout) {
            var ally = new Assault(new UUID(2, 2), -3.5, 70, 8.5);
            routes.add(new Route.Options(ally, List.of(), Map.of(), opening::equals));
        }
        return siege.routes(20, routes, this).get(walker.enemy());
    }

    @Test
    void aWalkerMovesToTheWeakerGateButCanAlsoHearAScoutAlreadyInTheGap() {
        var throughGate = choice(1, false);
        assertEquals(List.of(gate), throughGate.obstacles());
        assertEquals(new Cell(1, 70, 9), throughGate.steps().getLast());
        assertTrue(throughGate.blow(walker.enemy()).isEmpty());
        terrain.remove(opening);
        assertEquals(throughGate, choice(1, false));
        var throughGap = choice(1, true);
        assertTrue(throughGap.steps().contains(opening));
        assertTrue(throughGap.obstacles().isEmpty());
        var slow = choice(0.25, true);
        assertEquals(throughGate.obstacles(), slow.obstacles());
        assertEquals(throughGate.walkingSeconds() * 4, slow.walkingSeconds(), 0.001);
        terrain.put(opening, new Breach.Block("test:bedrock", 0));
        assertEquals(throughGate, choice(1, true));
    }

    @Test
    void aDiagonalFromTheNavigationStartCountsEvenWhenTheMobStandsOverAnEdge() {
        var overEdge = new Assault(walker.enemy(), 0.5, 70, 10.02);
        var danger = new Cell(-1, 70, 9);
        var gap = new Cell(-1, 70, 8);
        var exit = new Cell(-1, 70, 7);
        terrain.remove(gap);
        terrain.put(stone, new Breach.Block("test:gate", 15));
        var paths = ground(Map.of(start, List.of(gap), gap, List.of(exit)));
        var approach = new Approach(overEdge, core, start, stone, 1);
        var traps = Traps.forEnemy(Wave.Enemy.SKELETON, danger::equals);
        var options = approach.survey(paths, gap::equals, traps);
        assertEquals(List.of(stone), siege.routes(20, List.of(options), this).get(walker.enemy()).obstacles());
    }

    @Test
    void aSaferPathCanJoinTheDirectOneBeforeTheSameOpening() {
        var danger = new Cell(-1, 70, 9);
        var back = new Cell(0, 70, 10);
        var behind = new Cell(-1, 70, 10);
        var side = new Cell(-2, 70, 10);
        var merge = new Cell(-2, 70, 9);
        var gap = new Cell(-2, 70, 8);
        var exit = new Cell(-2, 70, 7);
        terrain.remove(gap);
        terrain.put(gate, new Breach.Block("test:stone", 80));
        var paths = ground(Map.of(start, List.of(danger, back), danger, List.of(merge), back, List.of(behind),
                behind, List.of(side), side, List.of(merge), merge, List.of(gap), gap, List.of(exit)));
        var approach = new Approach(walker, core, start, stone, 1);
        for (boolean visible : List.of(false, true)) {
            var traps = Traps.forEnemy(Wave.Enemy.SKELETON, cell -> visible && cell.equals(danger));
            var options = approach.survey(paths, gap::equals, traps);
            var choice = siege.routes(20, List.of(options), this).get(walker.enemy());
            assertEquals(visible ? List.of(back, behind, side, merge, gap, exit) : List.of(danger, merge, gap, exit),
                    choice.steps());
        }
    }

    private enum Sight { TURN, ENTRANCE, SCOUT }

    @ParameterizedTest
    @EnumSource(Sight.class)
    void anOpeningCanTurnAlongTheWallBeforeItReachesTheOtherSide(Sight sight) {
        var turn = new Cell(1, 70, 9);
        var side = new Cell(2, 70, 8);
        var exit = new Cell(2, 70, 7);
        var path = Map.of(start, List.of(turn), turn, List.of(gate), gate, List.of(side), side, List.of(gate, exit));
        terrain.put(stone, new Breach.Block("test:gate", 20));
        terrain.remove(gate);
        var routes = new Approach(walker, core, start, stone, 1).survey(ground(path), cell ->
                sight == Sight.TURN && cell.equals(side) || sight == Sight.ENTRANCE && cell.equals(gate));
        var scout = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        var report = new Route.Options(scout, List.of(), Map.of(), cell -> sight == Sight.SCOUT && cell.equals(gate));
        var result = siege.routes(20, List.of(routes, report), this).get(walker.enemy());
        assertEquals(List.of(turn, gate, side, exit), result.steps());
        assertEquals(4 + Math.sqrt(53), result.walkingSeconds(), 0.000001);
    }

    private Approach.Ground ground(Map<Cell, List<Cell>> path) {
        return new Approach.Ground() {
            public List<Cell> steps(Cell from) { return path.getOrDefault(from, List.of()); }
            public List<Cell> barriers(Cell from, Cell ahead) { return ApproachTest.this.barriers(from, ahead); }
        };
    }

    @ParameterizedTest
    @CsvSource({"-1,false", "1,false", "-1,true", "1,true"})
    void aVisibleEntranceIsNotLostWhenANearbyPathMergesAtTheCorner(int sign, boolean diagonal) {
        var turn = new Cell(sign, 70, 9);
        var other = new Cell(2 * sign, 70, 9);
        var entrance = new Cell(sign, 70, 8);
        var side = new Cell(2 * sign, 70, 8);
        var exit = new Cell(2 * sign, 70, 7);
        var path = Map.of(start, List.of(turn), turn, diagonal ? List.of(entrance, side) : List.of(entrance, other),
                other, List.of(side), entrance, List.of(side), side, List.of(entrance, exit));
        terrain.put(stone, new Breach.Block("test:gate", 20));
        terrain.remove(entrance);
        terrain.remove(side);
        var routes = new Approach(walker, core, start, stone, 1).survey(ground(path), cell -> false);
        var scout = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        var report = new Route.Options(scout, List.of(), Map.of(), entrance::equals);
        var result = siege.routes(20, List.of(routes, report), this).get(walker.enemy());
        assertEquals(List.of(turn, entrance, side, exit), result.steps());
        assertEquals(4 + Math.sqrt(53), result.walkingSeconds(), 0.000001);
    }

    @Test
    void aSidePocketDoesNotRevealTheHiddenPathByBacktracking() {
        var turn = new Cell(1, 70, 9);
        var pocket = new Cell(2, 70, 8);
        var exit = new Cell(1, 70, 7);
        var path = Map.of(start, List.of(turn), turn, List.of(gate), gate, List.of(pocket, exit), pocket, List.of(gate));
        terrain.put(stone, new Breach.Block("test:gate", 20));
        terrain.remove(gate);
        var routes = new Approach(walker, core, start, stone, 1).survey(ground(path), pocket::equals);
        assertEquals(List.of(stone), siege.routes(20, List.of(routes), this).get(walker.enemy()).obstacles());
    }

    @Test
    void aVisiblePocketWithABackExitCannotRevealTheHiddenPathByReturningToTheSameCell() {
        var hidden = new Cell(1, 67, 9);
        var pocket = new Cell(2, 67, 9);
        var front = new Cell(2, 67, 10);
        var exit = new Cell(1, 67, 8);
        var path = Map.of(start, List.of(hidden), hidden, List.of(pocket, exit),
                pocket, List.of(hidden, front), front, List.of(pocket));
        terrain.put(start, new Breach.Block("test:door", 60));
        var options = new Approach(walker, core, start, start, 1).survey(ground(path), cell -> false);
        var scout = new Assault(new UUID(2, 2), 2.5, 67, 10.5);
        var report = new Route.Options(scout, List.of(), Map.of(), pocket::equals);
        var result = siege.routes(20, List.of(options, report), this).get(walker.enemy());
        assertEquals(List.of(start), result.obstacles());
    }

    @ParameterizedTest
    @CsvSource({"0,10", "-1,9"})
    void theShorterLoopDoesNotReplaceAnIndependentApproachToAVisibleEntrance(int x, int z) {
        var hidden = new Cell(1, 70, 9);
        var visible = new Cell(2, 70, 9);
        var front = new Cell(2, 70, 10);
        var back = new Cell(x, 70, z);
        var middle = new Cell(-1, 70, 10);
        var left = new Cell(0, 70, 11);
        var right = new Cell(1, 70, 11);
        var path = Map.of(start, List.of(hidden, back), hidden, List.of(visible, gate),
                visible, List.of(hidden, front), front, List.of(visible),
                back, List.of(middle), middle, List.of(left), left, List.of(right), right, List.of(front));
        terrain.remove(gate);
        terrain.put(start, new Breach.Block("test:door", 60));
        var options = new Approach(walker, core, start, start, 1).survey(ground(path), visible::equals);
        var result = siege.routes(20, List.of(options), this).get(walker.enemy());
        assertEquals(List.of(back, middle, left, right, front, visible, hidden, gate), result.steps());
    }

    @Test
    void aVisibleRecessWithNoExitIsNotAPassage() {
        terrain.remove(opening);
        terrain.put(new Cell(-4, 70, 7), new Breach.Block("test:bedrock", 0));
        assertEquals(List.of(gate), choice(1, true).obstacles());
    }

    @Test
    void aThinDoorInTheStartingCellDoesNotTurnEverySideStepIntoAPassage() {
        terrain.put(start, new Breach.Block("test:door", 30));
        var routes = new Approach(walker, core, start, start, 1).survey(this, cell -> true);
        var result = siege.routes(20, List.of(routes), this).get(walker.enemy());
        assertEquals(List.of(start), result.obstacles());
    }

    @Test
    void aDropBeyondTheDoorCannotRevealAnEntranceByLoopingBackOntoTheRow() {
        var entrance = new Cell(-1, 67, 9);
        var ahead = new Cell(0, 68, 8);
        var exit = new Cell(-1, 68, 8);
        var path = Map.of(start, List.of(entrance, ahead, exit), entrance, List.of(exit),
                ahead, List.of(exit), exit, List.of(ahead, entrance));
        terrain.put(start, new Breach.Block("test:door", 60));
        var approach = new Approach(walker, new Cell(4, 70, 0), start, start, 1);
        var hidden = approach.survey(ground(path), cell -> cell.equals(exit) || cell.equals(ahead));
        var visible = approach.survey(ground(path), entrance::equals);
        assertEquals(List.of(start), siege.routes(20, List.of(hidden), this).get(walker.enemy()).obstacles());
        assertEquals(List.of(entrance, exit), siege.routes(20, List.of(visible), this).get(walker.enemy()).steps());
    }

    @Test
    void whenDirectlyAboveTheCoreThereIsNoHorizontalRowToSearch() {
        var above = new Cell(0, 76, 0);
        terrain.put(above, new Breach.Block("test:door", 60));
        var attacker = new Assault(walker.enemy(), 0.85, 76, 0.65);
        var options = new Approach(attacker, core, above, above, 1).survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) { return fail("No horizontal direction"); }
            public List<Cell> barriers(Cell from, Cell ahead) { return List.of(above); }
        }, cell -> true);
        assertEquals(List.of(above), siege.routes(20, List.of(options), this).get(attacker.enemy()).obstacles());
    }

    @ParameterizedTest
    @CsvSource({"false,1,0", "true,1,0", "false,-1,0", "true,-1,0",
            "false,1,1", "true,1,1", "false,-1,1", "true,-1,1",
            "false,1,-1", "true,1,-1", "false,-1,-1", "true,-1,-1"})
    void grazingTheEdgeOfADoorKeepsTheSearchAcrossTheDirectionOfTravel(boolean alongX, int sign, int offset) {
        int depth = 9 * sign;
        var origin = alongX ? new Cell(depth, 70, offset) : new Cell(offset, 70, depth);
        var door = alongX ? new Cell(depth, 70, offset + 1) : new Cell(offset + 1, 70, depth);
        var entrance = alongX ? new Cell(depth, 70, offset - 1) : new Cell(offset - 1, 70, depth);
        var exit = alongX ? new Cell(8 * sign, 70, offset - 1) : new Cell(offset - 1, 70, 8 * sign);
        var feet = depth + 0.5 + 0.15 * sign;
        var mob = new Assault(walker.enemy(), alongX ? feet : offset + 0.85, 70, alongX ? offset + 0.85 : feet);
        var edge = depth + (sign > 0 ? 0 : 13.0 / 16);
        var shape = alongX ? new Breach.Shape(door, edge, 70, offset + 1, edge + 3.0 / 16, 71, offset + 2)
                : new Breach.Shape(door, offset + 1, 70, edge, offset + 2, 71, edge + 3.0 / 16);
        var aim = siege.aim(20, mob, List.of()).orElseThrow();
        var first = aim.barrier(0.6, 1.95, (dx, dz) -> List.of(shape)).orElseThrow();
        assertEquals(door, first);
        terrain.remove(exit);
        terrain.put(door, new Breach.Block("test:door", 60));
        var path = Map.of(origin, List.of(entrance), entrance, List.of(exit));
        var options = new Approach(mob, core, origin, first, 1).survey(ground(path), entrance::equals);
        var result = siege.routes(20, List.of(options), this).get(mob.enemy());
        assertEquals(List.of(entrance, exit), result.steps());
        assertEquals(2 + Math.hypot(8, offset - 1), result.walkingSeconds(), 0.000001);
    }

    @Test
    void noObstacleIsHitWhenTheFirstContactAlsoReachesTheCore() {
        var attacker = new Assault(walker.enemy(), 2.9, 70, 3.9);
        var origin = new Cell(2, 70, 3);
        var coreCorner = new Breach.Shape(new Cell(1, 70, 1), 1, 70, 1, 2, 71, 2);
        var lower = new Breach.Shape(new Cell(2, 70, 1), 2, 70, 1, 3, 71, 2);
        var upper = new Breach.Shape(new Cell(2, 71, 1), 2, 71, 1, 3, 72, 2);
        terrain.put(lower.part(), new Breach.Block("minecraft:stone", 30));
        terrain.put(upper.part(), new Breach.Block("minecraft:bedrock", 0));
        var aim = siege.aim(20, attacker, List.of()).orElseThrow();
        for (var shapes : List.of(List.of(coreCorner, lower, upper), List.of(coreCorner, upper, lower))) {
            Breach.Trace trace = (dx, dz) -> shapes;
            var first = aim.barrier(0.6F, 1.95F, trace).orElseThrow();
            var approach = new Approach(attacker, core, origin, first, 1);
            var options = approach.survey(new Approach.Ground() {
                public List<Cell> steps(Cell from) { return List.of(); }
                public List<Cell> barriers(Cell from, Cell ahead) {
                    return approach.barriersFromStart(ahead, 0.6F, 1.95F, trace);
                }
            }, cell -> true);
            assertTrue(siege.routes(20, List.of(options), this).isEmpty());
        }
    }

    @ParameterizedTest
    @CsvSource({"2.55,70.99,2.99,71,71,70", "2.45,69.9375,2.60,70,69,69"})
    void reachingTheCoreTogetherWithTheStoneAlsoRulesOutHittingTheDoorBesideIt(
            double x, double y, double z, int floor, int stoneY, int doorY) {
        var attacker = new Assault(walker.enemy(), x, y, z);
        var origin = new Cell(2, floor, 2);
        var corner = new Breach.Shape(new Cell(1, 70, 1), 1, 70, 1, 2, 71, 2);
        var roof = new Breach.Shape(new Cell(1, 71, 1), 1, 71, 1, 2, 72, 2);
        var stone = new Breach.Shape(new Cell(1, stoneY, 1), 1, stoneY, 1, 2, stoneY + 1, 2);
        var door = new Breach.Shape(new Cell(2, doorY, 1), 2, doorY, 1, 3, doorY + 1, 1.1875);
        var top = new Breach.Shape(new Cell(2, doorY + 1, 1), 2, doorY + 1, 1, 3, doorY + 2, 1.1875);
        terrain.put(door.part(), new Breach.Block("minecraft:oak_door", 60));
        terrain.put(top.part(), terrain.get(door.part()));
        terrain.put(stone.part(), new Breach.Block("minecraft:stone", 30));
        var aim = siege.aim(20, attacker, List.of()).orElseThrow();
        assertEquals(Assault.Action.ADVANCE, aim.order(x, y + 1.74, z, part -> stoneY == 71, false, false).action());
        for (var shapes : List.of(List.of(corner, stone, door, top), List.of(stone, corner, door, top))) {
            var collisions = new ArrayList<>(shapes);
            if (stoneY == 69) collisions.add(roof);
            Breach.Trace trace = (dx, dz) -> collisions;
            var first = aim.barrier(0.6F, 1.95F, trace).orElseThrow();
            var approach = new Approach(attacker, core, origin, first, 4.6);
            var options = approach.survey(new Approach.Ground() {
                public List<Cell> steps(Cell from) { return fail("Already at the core"); }
                public List<Cell> barriers(Cell from, Cell ahead) {
                    return approach.barriersFromStart(ahead, 0.6F, 1.95F, trace);
                }
            }, cell -> true);
            assertTrue(options.paths().isEmpty());
            assertTrue(options.passages().isEmpty());
            assertTrue(siege.routes(20, List.of(options), this).isEmpty());
        }
    }

    @Test
    void aChestReachedTogetherWithTheCoreDoesNotLengthenTheBreach() {
        double radius = 0.6F / 2;
        double scale = 1633.0 / 1024;
        var origin = new Cell(3, 70, 3);
        var stone = new Cell(1, 70, 2);
        var chest = new Cell(1, 71, 2);
        var ore = new Cell(1, 70, 3);
        var turn = new Cell(2, 70, 3);
        terrain.put(stone, new Breach.Block("minecraft:stone", 30));
        terrain.put(chest, new Breach.Block("minecraft:chest", 50));
        terrain.put(ore, new Breach.Block("minecraft:iron_ore", 60));
        var shapes = List.of(new Breach.Shape(stone, 1, 70, 2, 2, 71, 3),
                new Breach.Shape(chest, 1.0625, 71, 2.0625, 1.9375, 71.875, 2.9375),
                new Breach.Shape(new Cell(1, 70, 1), 1, 70, 1, 2, 71, 2));
        Breach.Trace trace = (dx, dz) -> shapes;
        for (double shift : List.of(0.0, 1e-12, -1e-12, -1e-5)) {
            var attacker = new Assault(walker.enemy(), 0.5 + (1.4375 + radius) * scale + shift,
                    70, 0.5 + (1.5 + radius) * scale);
            var aim = siege.aim(20, attacker, List.of()).orElseThrow();
            var first = aim.barrier(0.6F, 1.95F, trace).orElseThrow();
            assertEquals(stone, first);
            var approach = new Approach(attacker, core, origin, first, 4.6);
            var options = approach.survey(new Approach.Ground() {
                public List<Cell> steps(Cell from) { return from.equals(origin) ? List.of(turn) : List.of(); }
                public List<Cell> barriers(Cell from, Cell ahead) {
                    if (from.equals(turn)) return List.of(ore);
                    return approach.barriersFromStart(ahead, 0.6F, 1.95F, trace);
                }
            }, cell -> true);
            var choice = siege.routes(20, List.of(options), this).get(attacker.enemy());
            assertEquals(List.of(shift == -1e-5 ? ore : stone), choice.obstacles());
        }
    }

    @Test
    void grazingAnUnbreakableCornerDoesNotPreventTheBreachButEnteringItDoes() {
        var target = new Cell(2, 70, 2);
        var origin = new Cell(-2, 70, 0);
        var wall = new Cell(0, 70, 0);
        var corner = new Cell(0, 70, -1);
        var shapes = List.of(new Breach.Shape(wall, 0, 70, 0, 1, 71, 1),
                new Breach.Shape(corner, 0, 70, -1, 1, 71, 0));
        var grazing = new Assault(walker.enemy(), -1.4999999850988388, 70, 0.2499999850988388);
        var entering = new Assault(walker.enemy(), grazing.x(), 70, grazing.z() - 0.000001);
        var clear = new Approach(grazing, target, origin, wall, 1);
        var blocked = new Approach(entering, target, origin, wall, 1);
        assertEquals(List.of(wall), clear.barriersFromStart(wall, 1.4F, 0.9F, (dx, dz) -> shapes));
        assertEquals(List.of(wall, corner), blocked.barriersFromStart(wall, 1.4F, 0.9F, (dx, dz) -> shapes));
    }

    @Test
    void aDiagonalBreachCountsOnlyIntersectedBlocksInTheFirstRow() {
        var attacker = new Assault(walker.enemy(), 4.5, 70, 4.5);
        var origin = new Cell(4, 70, 4);
        var firstX = new Cell(3, 70, 4);
        var firstZ = new Cell(4, 70, 3);
        var corner = new Cell(3, 70, 3);
        var acrossX = new Cell(3, 70, 2);
        var acrossZ = new Cell(2, 70, 3);
        var nextRow = new Cell(2, 70, 2);
        var outside = new Cell(1, 70, 3);
        for (var first : List.of(firstX, firstZ, corner)) {
            var shapes = List.of(first, corner, acrossX, acrossZ, nextRow, outside).stream().map(cell ->
                    new Breach.Shape(cell, cell.x(), 70, cell.z(), cell.x() + 1, 71, cell.z() + 1)).toList();
            var approach = new Approach(attacker, core, origin, first, 1);
            var parts = approach.barriersFromStart(first, 0.6, 1.95, (dx, dz) -> shapes);
            if (first.equals(firstX)) assertEquals(List.of(firstX, corner, acrossX), parts);
            if (first.equals(firstZ)) assertEquals(List.of(firstZ, corner, acrossZ), parts);
            if (first.equals(corner)) assertEquals(List.of(corner, acrossZ), parts);
        }
    }

    @Test
    void aSideLaneCannotStartWithAnAttackThroughAnEarlierObstacle() {
        var diagonal = new Approach(walker, core, start, gate, 1);
        var panel = new Breach.Shape(stone, 0, 70, 8, 1, 72, 8.125);
        var close = new Breach.Shape(new Cell(0, 71, 9), 0, 71, 9, 1, 72, 9.125);
        assertTrue(diagonal.sideContact(stone, 0.6, 1.95, (dx, dz) -> List.of(panel, close)).isEmpty());
        assertEquals(stone, diagonal.sideContact(stone, 0.6, 1.95, (dx, dz) -> List.of(panel)).orElseThrow());
    }

    @Test
    void theFirstCollisionCanBeUnbreakableWhenTheNearbyGateIsNot() {
        terrain.put(stone, new Breach.Block("test:bedrock", 0));
        var aim = siege.aim(20, walker, List.of()).orElseThrow();
        Breach.Trace trace = (dx, dz) -> List.of(new Breach.Shape(stone, 0, 70, 8, 1, 71, 9));
        assertTrue(aim.obstacle(0.6, 1.95, trace, this).isEmpty());
        var face = aim.barrier(0.6, 1.95, trace).orElseThrow();
        var options = new Approach(walker, core, start, face, 1).survey(this, cell -> true);
        assertEquals(List.of(gate), siege.routes(20, List.of(options), this).get(walker.enemy()).obstacles());
    }

    @Test
    void anUnbreakableGateIsNotAnAlternativeToTheWall() {
        terrain.put(gate, new Breach.Block("test:bedrock", 0));
        var result = choice(1, false);
        assertEquals(new Breach.Blow(walker.enemy(), stone), result.blow(walker.enemy()).orElseThrow());
        assertEquals(9, result.walkingSeconds(), 0.001);
    }
}
