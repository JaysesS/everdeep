package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.ClimberAccess;
import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Approach;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AssaultNavigationTest {
    @Test
    void bothDefendersSeeOnlyGateDamageAndNoStrikeWhileTheWalkerUsesTheReportedGap() {
        var core = new Cell(0, 70, 0);
        var gate = new Cell(0, 70, 8);
        var stone = new Cell(1, 70, 8);
        var gap = new Cell(-1, 70, 8);
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var first = new ArrayList<Participant.Notice>();
        var second = new ArrayList<Participant.Notice>();
        var team = List.of(new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, first::add),
                new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, second::add));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(Siege.Stage.BATTLE, first.getLast().view().stage());
        assertEquals(first, second);
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var blocks = mock(WallBlocks.class);
        when(blocks.material(SiegeData.pos(gate))).thenReturn(new Breach.Block("test:gate", 30));
        when(blocks.material(SiegeData.pos(stone))).thenReturn(new Breach.Block("test:stone", 80));
        record Crack(BlockPos pos, int stage) {}
        var left = new ArrayList<Crack>();
        var right = new ArrayList<Crack>();
        var walls = new SiegeWalls(mock(Level.class), blocks, () -> List.of(
                new SiegeWalls.Viewer(new Vec3(-2, 70, 7), p -> left.add(new Crack(p.getPos(), p.getProgress()))),
                new SiegeWalls.Viewer(new Vec3(2, 70, 7), p -> right.add(new Crack(p.getPos(), p.getProgress())))));
        var mob = new Assault(new UUID(2, 1), 0.5, 70, 9.5);
        var scout = new Assault(new UUID(2, 2), -0.5, 70, 9.5);
        var paths = List.of(new Route(List.of(), List.of(stone), 5), new Route(List.of(), List.of(gate), 5),
                new Route(List.of(stone), List.of(), 15));
        var report = new Route.Options(scout, List.of(), Map.of(), gap::equals);
        var navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
        var path = new AssaultPath();
        path.position(new Node(-1, 70, 8));
        for (long tick : List.of(20L, 40L, 60L)) {
            boolean open = tick == 40;
            var options = new Route.Options(mob, paths,
                    open ? Map.of(gap, new Route(List.of(gap), List.of(), 8)) : Map.of(), cell -> false);
            var choice = siege.routes(tick, List.of(options, report), walls).get(mob.enemy());
            var blows = new ArrayList<Breach.Blow>();
            path.follow(navigation, mob.enemy(), choice, blows::add);
            assertEquals(!open, siege.breach(tick, blows, walls));
            assertEquals(tick == 60 ? 2 : 1, left.size());
            assertEquals(left, right);
        }
        verify(navigation).moveTo(argThat((Path route) -> route.getTarget().equals(SiegeData.pos(gap))), eq(1.0));
        assertEquals(List.of(new Crack(SiegeData.pos(gate), 1), new Crack(SiegeData.pos(gate), 3)), left);
        assertEquals(80, siege.remaining(stone, walls.block(stone)));
    }

    @Test
    void aDoorInTheSameRowAsTheCoreCanStillBeBreached() {
        var core = new Cell(0, 70, 0);
        var start = new Cell(3, 70, 3);
        var door = new Cell(1, 70, 2);
        var zombie = new Assault(new UUID(2, 1), 3.3, 70, 3.7);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var blocks = mock(WallBlocks.class);
        when(blocks.material(SiegeData.pos(door))).thenReturn(new Breach.Block("minecraft:oak_door", 60));
        var walls = new SiegeWalls(mock(Level.class), blocks, List::of);
        var shapes = new ArrayList<Breach.Shape>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                shapes.add(new Breach.Shape(new Cell(x, 70, z), x, 70, z, x + 1, 71, z + 1));
            }
        }
        shapes.add(new Breach.Shape(door, 1.8125, 70, 2, 2, 71, 3));
        shapes.add(new Breach.Shape(new Cell(1, 71, 2), 1.8125, 71, 2, 2, 72, 3));
        Breach.Trace trace = (dx, dz) -> shapes;
        var aim = siege.aim(20, zombie, List.of()).orElseThrow();
        assertEquals(Assault.Action.ADVANCE, aim.order(3.3, 71.74, 3.7, part -> true, false, false).action());
        var first = aim.barrier(0.6F, 1.95F, trace).orElseThrow();
        assertEquals(door, first);
        var approach = new Approach(zombie, core, start, first, 1);
        var options = approach.survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) { return List.of(); }
            public List<Cell> barriers(Cell from, Cell ahead) {
                return AssaultPath.fromStart(approach, ahead, 0.6F, 1.95F, trace,
                        pos -> pos.equals(SiegeData.pos(door).above()) ? pos.below() : pos);
            }
        }, cell -> true);
        var choice = siege.routes(20, List.of(options), walls).get(zombie.enemy());
        assertNotNull(choice);
        assertEquals(List.of(door), choice.obstacles());
        assertTrue(siege.breach(20, List.of(choice.blow(zombie.enemy()).orElseThrow()), walls));
        assertEquals(55, siege.remaining(door, walls.block(door)));
        assertEquals(1000, siege.view().orElseThrow().health());
        var roof = new Cell(1, 71, 0);
        shapes.addFirst(new Breach.Shape(roof, 1, 71, 0, 2, 72, 1));
        var parts = AssaultPath.fromStart(approach, first, 0.6F, 1.95F, trace,
                pos -> pos.equals(SiegeData.pos(door).above()) ? pos.below() : pos);
        assertEquals(List.of(door), parts);
    }

    @Test
    void aSpiderHitsTheWoodenDoorWhenTheBedrockBesideItDoesNotBlockItsBody() {
        var core = new Cell(5, 70, 0);
        var start = new Cell(0, 70, 10);
        var wood = new Cell(2, 70, 9);
        var bedrock = new Cell(3, 70, 9);
        var iron = new Cell(0, 70, 9);
        var spider = new Assault(new UUID(2, 1), 0.95, 70, 10.8);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var blocks = mock(WallBlocks.class);
        when(blocks.material(SiegeData.pos(wood))).thenReturn(new Breach.Block("minecraft:oak_door", 60));
        when(blocks.material(SiegeData.pos(iron))).thenReturn(new Breach.Block("minecraft:iron_door", 100));
        when(blocks.material(SiegeData.pos(bedrock))).thenReturn(new Breach.Block("minecraft:bedrock", 0));
        var walls = new SiegeWalls(mock(Level.class), blocks, List::of);
        var shapes = List.of(new Breach.Shape(wood, 2, 70, 9, 3, 71, 9.1875),
                new Breach.Shape(bedrock, 3, 70, 9, 4, 71, 10),
                new Breach.Shape(iron, 0, 70, 9, 0.1875, 71, 10));
        Breach.Trace trace = (dx, dz) -> shapes;
        var aim = siege.aim(20, spider, List.of()).orElseThrow();
        var first = aim.barrier(1.4, 0.9, trace).orElseThrow();
        assertEquals(wood, first);
        var approach = new Approach(spider, core, start, first, 1);
        var options = approach.survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) { return List.of(); }
            public List<Cell> barriers(Cell from, Cell ahead) {
                return AssaultPath.fromStart(approach, ahead, 1.4, 0.9, trace, pos -> pos);
            }
        }, cell -> true);
        var choice = siege.routes(20, List.of(options), walls).get(spider.enemy());
        assertEquals(List.of(wood), choice.obstacles());
        assertTrue(siege.breach(20, List.of(choice.blow(spider.enemy()).orElseThrow()), walls));
        assertEquals(55, siege.remaining(wood, walls.block(wood)));
        assertEquals(100, siege.remaining(iron, walls.block(iron)));
    }

    @Test
    void planningCountsBothRowsOfStoneButOnlyOneHalfOfEachDoor() {
        var lower = new BlockPos(-4, 70, 8);
        var upper = lower.above();
        var stone = lower.east();
        var stacked = upper.above();
        var hit = AssaultPath.parts(List.of(upper, lower, upper, stone, stone.above(), stacked, stacked.above()),
                pos -> pos.getX() != -4 ? pos : pos.getY() < 72 ? lower : stacked);
        assertEquals(List.of(SiegeData.cell(upper), SiegeData.cell(stone), SiegeData.cell(stone.above()),
                SiegeData.cell(stacked)), hit);
    }

    @Test
    void crossingCoversThinDoorEdgesAndTheWidthOfAWideMob() {
        var cell = new Cell(-4, 70, 8);
        var doorway = AssaultPath.crossing(cell, false, 69.5, 0.6, 1.95);
        assertEquals(8, doorway.minZ);
        assertEquals(9, doorway.maxZ);
        assertEquals(69.5, doorway.minY);
        assertEquals(71.45, doorway.maxY, 1e-6);
        assertEquals(-3.8, doorway.minX);
        assertEquals(-3.2, doorway.maxX);
        var wide = AssaultPath.crossing(cell, true, 70, 1.4, 0.9);
        assertEquals(-4, wide.minX);
        assertEquals(-3, wide.maxX);
        assertEquals(8.3, wide.minZ);
        assertEquals(9.7, wide.maxZ);
    }

    @Test
    void whenAGapOpensTheSameWalkerStopsHittingAndMovesThroughTheChosenCells() {
        var navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
        var enemy = new UUID(2, 1);
        var gate = new Cell(0, 70, 8);
        var gap = new Cell(-1, 70, 8);
        var turn = new Cell(-1, 70, 9);
        var blows = new ArrayList<Cell>();
        var through = new Route(List.of(), List.of(gate), 5);
        var around = new Route(List.of(turn, gap), List.of(), 8);
        var path = new AssaultPath();
        path.position(new Node(-1, 70, 9));
        path.position(new Node(-1, 70, 8));
        path.follow(navigation, enemy, through, blow -> blows.add(blow.part()));
        assertEquals(List.of(gate), blows);
        verify(navigation, never()).moveTo(any(Path.class), anyDouble());
        path.follow(navigation, enemy, around, blow -> fail());
        verify(navigation).moveTo(argThat((Path route) -> route.getNodeCount() == 2
                && route.getNodePos(0).equals(SiegeData.pos(turn)) && route.getTarget().equals(SiegeData.pos(gap))), eq(1.0));
        path.follow(navigation, enemy, through, blow -> blows.add(blow.part()));
        verify(navigation, times(3)).stop();
        assertEquals(List.of(gate, gate), blows);
    }

    private void pursue(PathNavigation navigation, double targetX, boolean bow, boolean close, boolean switched) {
        var core = new Cell(-4, 70, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new UUID(1, 1);
        var mob = new UUID(2, 1);
        var defender = new Participant(player, Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(defender)));
        assertTrue(siege.deploy(group -> mob));
        var target = new Assault.Defender(player, targetX, 70, 0.5, true, true, false, false);
        var aim = siege.aim(20, new Assault(mob, 0.5, 70, 0.5), List.of(target)).orElseThrow();
        var order = aim.order(0.5, 71.5, 0.5, part -> fail(), bow, close);
        assertEquals(player, order.defender());
        WaveAssault.navigate(navigation, order, switched, new Vec3(targetX, 70, 0.5), () -> fail(), () -> fail());
    }

    private PathNavigation navigationWithPaths() {
        var navigation = mock(PathNavigation.class, withSettings().defaultAnswer(CALLS_REAL_METHODS)
                .extraInterfaces(NavigationAccess.class));
        doAnswer(call -> {
            // Install the path through vanilla moveTo without asking a live mob to trim its nodes.
            Path path = call.getArgument(0);
            path.setNextNodeIndex(path.getNodeCount());
            call.callRealMethod();
            path.setNextNodeIndex(0);
            return true;
        }).when(navigation).moveTo(any(Path.class), anyDouble());
        return navigation;
    }

    @Test
    void aLocalPathAboveTheCoreIsNotMistakenForAnActiveApproachInMidair() {
        var navigation = navigationWithPaths();
        var path = new AssaultPath();
        var attacker = new Assault(new UUID(2, 1), 0.5, 71.5, 4.5);
        var turn = path.position(new Node(1, 72, 3));
        var gap = path.position(new Node(0, 72, 0));
        path.follow(navigation, attacker.enemy(), new Route(List.of(turn, gap), List.of(), 2), hit -> fail());
        assertEquals(SiegeData.pos(turn), navigation.getPath().getNextNodePos());
        var aim = new Assault.Aim(attacker, new Cell(0, 70, 0), null);
        var order = aim.order(0.5, 73.24, 4.5, part -> false, false, false);
        var target = new BlockPos(0, 71, 0);
        doReturn(null).when(navigation).createPath(eq(target), anyInt());
        WaveAssault.navigate(navigation, order, false, Vec3.atBottomCenterOf(target), () -> fail(), () -> false);
        assertTrue(navigation.isDone());
    }

    @Test
    void aFreeApproachReplacesAnUnfinishedSidePathButKeepsAnActiveCorePath() {
        var navigation = navigationWithPaths();
        var core = new Cell(0, 70, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var walker = new Assault(new UUID(2, 1), 0.5, 71, 2.99);
        var door = new Cell(0, 71, 2);
        var blocks = mock(WallBlocks.class);
        when(blocks.material(SiegeData.pos(door))).thenReturn(new Breach.Block("minecraft:iron_door", 100));
        var walls = new SiegeWalls(mock(Level.class), blocks, List::of);
        var path = new AssaultPath();
        var gap = path.position(new Node(8, 71, 1));
        var before = new Approach(walker, core, door, door, 4.6).survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) {
                if (from.x() == 8) return List.of(gap);
                return List.of(path.position(new Node(from.x() + 1, 71, 2)));
            }
            public List<Cell> barriers(Cell from, Cell ahead) { return List.of(door); }
        }, cell -> true);
        var route = siege.routes(20, List.of(before), walls).get(walker.enemy());
        path.follow(navigation, walker.enemy(), route, hit -> fail());
        navigation.getPath().setNextNodeIndex(2);
        assertFalse(navigation.isDone());
        assertEquals(SiegeData.pos(gap), navigation.getPath().getTarget());
        assertEquals(new BlockPos(3, 71, 2), navigation.getPath().getNextNodePos());
        var attacker = new Assault(walker.enemy(), 2.55, 70.9375, 2.99);
        var aim = siege.aim(40, attacker, List.of()).orElseThrow();
        var order = aim.order(2.55, 72.6775, 2.99, part -> true, false, false);
        assertEquals(Assault.Action.ADVANCE, order.action());
        Breach.Trace trace = (dx, dz) -> List.of(new Breach.Shape(new Cell(1, 71, 1), 1, 71, 1, 2, 72, 2),
                new Breach.Shape(new Cell(1, 70, 1), 1, 70, 1, 2, 71, 2));
        var first = aim.barrier(0.6F, 1.95F, trace).orElseThrow();
        var next = new Approach(attacker, core, new Cell(2, 71, 2), first, 4.6);
        var options = next.survey(new Approach.Ground() {
            public List<Cell> steps(Cell from) { return fail(); }
            public List<Cell> barriers(Cell from, Cell ahead) {
                return AssaultPath.fromStart(next, ahead, 0.6F, 1.95F, trace, pos -> pos);
            }
        }, cell -> true);
        assertTrue(siege.routes(40, List.of(options), walls).isEmpty());
        var target = SiegeData.pos(core).above();
        var destination = Vec3.atBottomCenterOf(target);
        var direct = new Path(List.of(new Node(1, 71, 2), new Node(1, 71, 1)), target, true);
        doReturn(direct).when(navigation).createPath(eq(target), anyInt());
        WaveAssault.navigate(navigation, order, false, destination, () -> fail(), () -> !options.isEmpty());
        assertEquals(new BlockPos(1, 71, 2), navigation.getPath().getNextNodePos());
        navigation.getPath().advance();
        doReturn(target).when(navigation).getTargetPos();
        doReturn(null).when(navigation).createPath(eq(target), anyInt());
        WaveAssault.navigate(navigation, order, false, destination, () -> fail(), () -> false);
        assertEquals(new BlockPos(1, 71, 1), navigation.getPath().getNextNodePos());
    }

    @Test
    void aHiddenGapAndUnbreakableWallDoNotCancelAnActiveApproachDuringAJump() {
        var core = new Cell(0, 70, 0);
        var target = SiegeData.pos(core).above();
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var attacker = new Assault(new UUID(2, 1), 0.68, 70.8, 9.5);
        var aim = siege.aim(40, attacker, List.of()).orElseThrow();
        var order = aim.order(0.68, 72.54, 9.5, part -> false, false, false);
        var wall = new Cell(0, 70, 8);
        var gap = new Cell(4, 71, 8);
        var options = new Route.Options(attacker, List.of(new Route(List.of(), List.of(wall), 2)),
                Map.of(gap, new Route(List.of(gap), List.of(), 3)), cell -> false);
        var world = mock(Breach.World.class);
        when(world.block(wall)).thenReturn(Breach.Block.of("minecraft:bedrock", -1));
        var navigation = navigationWithPaths();
        var destination = Vec3.atBottomCenterOf(target);
        var path = new Path(List.of(new Node(0, 70, 9), new Node(1, 71, 9), new Node(2, 71, 9)), target, false);
        navigation.moveTo(path, 1);
        path.advance();
        doReturn(null).when(navigation).createPath(eq(target), anyInt());
        WaveAssault.navigate(navigation, order, false, destination, () -> fail(), () -> !options.isEmpty());
        var choice = siege.routes(40, List.of(options), world).get(attacker.enemy());
        assertNull(choice);
        assertFalse(navigation.isDone());
        WaveAssault.approachCore(navigation, destination);
        assertFalse(navigation.isDone());
        assertEquals(new BlockPos(1, 71, 9), navigation.getPath().getNextNodePos());
    }

    @Test
    void onlyABlockedAdvanceWithoutAFiringPositionStopsForABreach() {
        var navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
        var enemy = new Assault(new UUID(2, 1), 0.5, 70, 0.5);
        var aim = new Assault.Aim(enemy, new Cell(4, 70, 0), null);
        var destination = new Vec3(4.5, 71, 0.5);
        var archer = aim.order(0.5, 71.5, 0.5, part -> false, true, false);
        WaveAssault.navigate(navigation, archer, false, destination, () -> true, () -> fail());
        verifyNoInteractions(navigation);
        var surveys = new ArrayList<String>();
        WaveAssault.navigate(navigation, archer, false, destination, () -> false, () -> surveys.add("archer"));
        var melee = aim.order(0.5, 71.5, 0.5, part -> false, false, false);
        WaveAssault.navigate(navigation, melee, false, destination, () -> fail(), () -> surveys.add("melee"));
        assertEquals(List.of("archer", "melee"), surveys);
        verifyNoInteractions(navigation);
        var hits = new ArrayList<Breach.Blow>();
        var wall = new Cell(1, 70, 0);
        var breach = new Route(List.of(), List.of(wall), 1);
        var other = new UUID(2, 2);
        new AssaultPath().follow(navigation, enemy.enemy(), breach, hits::add);
        new AssaultPath().follow(navigation, other, breach, hits::add);
        assertEquals(List.of(new Breach.Blow(enemy.enemy(), wall), new Breach.Blow(other, wall)), hits);
        verify(navigation, times(2)).stop();
        verify(navigation, never()).moveTo(anyDouble(), anyDouble(), anyDouble(), anyDouble());
        when(navigation.isDone()).thenReturn(true);
        WaveAssault.navigate(navigation, melee, false, destination, () -> fail(), () -> false);
        verify(navigation).moveTo(4.5, 71, 0.5, 1);
    }

    @Test
    void aSpiderStopsClimbingTowardsTheOldTargetEvenWhenThePathWasAlreadyFinished() {
        var navigation = mock(WallClimberNavigation.class, withSettings().extraInterfaces(
                NavigationAccess.class, ClimberAccess.class));
        var fallback = new AtomicReference<>(new BlockPos(10, 0, 0));
        doAnswer(call -> {
            fallback.set(call.getArgument(0));
            return null;
        }).when((ClimberAccess) navigation).everdeep$climbTarget(any());
        var steps = new ArrayList<BlockPos>();
        doAnswer(call -> {
            if (fallback.get() != null) steps.add(fallback.get());
            return null;
        }).when(navigation).tick();
        navigation.tick();
        pursue(navigation, 1.5, false, true, true);
        navigation.tick();
        assertEquals(List.of(new BlockPos(10, 0, 0)), steps);
    }

    @Test
    void aDelayedRecalculationCannotResumeTheOldChaseAfterAShot() {
        var navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
        var destination = new AtomicReference<>(new BlockPos(10, 70, 0));
        var delayed = new AtomicBoolean(true);
        var access = (NavigationAccess) navigation;
        doAnswer(call -> {
            destination.set(call.getArgument(0));
            return null;
        }).when(access).everdeep$destination(any());
        doAnswer(call -> {
            delayed.set(call.getArgument(0));
            return null;
        }).when(access).everdeep$delayed(anyBoolean());
        var steps = new ArrayList<BlockPos>();
        doAnswer(call -> {
            if (delayed.get() && destination.get() != null) steps.add(destination.get());
            return null;
        }).when(navigation).tick();
        pursue(navigation, 10.5, true, false, false);
        navigation.tick();
        assertTrue(steps.isEmpty());
        assertFalse(delayed.get());
        assertNull(destination.get());
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "false,true,false", "true,false,false",
            "false,false,true", "true,false,true"})
    void aJumpBetweenOrdersCannotEraseOrRestartThePath(
            boolean startedOnGround, boolean switched, boolean toCore) {
        var navigation = mock(PathNavigation.class, withSettings().defaultAnswer(CALLS_REAL_METHODS)
                .extraInterfaces(NavigationAccess.class));
        var target = new BlockPos(4, 70, 0);
        var path = new Path(List.of(new Node(2, 70, 0), new Node(3, 70, 0), new Node(4, 70, 0)), target, true);
        // Seed the current path without asking the mock for block states.
        path.setNextNodeIndex(path.getNodeCount());
        navigation.moveTo(path, 1);
        path.setNextNodeIndex(1);
        assertFalse(navigation.isDone());
        var delayed = new AtomicBoolean(!startedOnGround);
        var destination = new AtomicReference<>(target);
        doAnswer(call -> destination.get()).when(navigation).getTargetPos();
        doAnswer(call -> {
            delayed.set(call.getArgument(0));
            return null;
        }).when((NavigationAccess) navigation).everdeep$delayed(anyBoolean());
        doAnswer(call -> {
            destination.set(call.getArgument(0));
            return null;
        }).when((NavigationAccess) navigation).everdeep$destination(any());
        // Vanilla clears the route before attempting to replace it on a later tick.
        doAnswer(call -> {
            if (delayed.get() && destination.get() != null) {
                navigation.stop();
                navigation.moveTo(navigation.createPath(destination.get(), 0), 1);
            }
            return null;
        }).when(navigation).tick();
        doReturn(startedOnGround ? path : null).when(navigation).createPath(eq(target), anyInt());
        doReturn(true).when(navigation).moveTo(same(path), anyDouble());
        if (toCore) {
            var attacker = new Assault(new UUID(2, 1), 0.5, 70, 0.5);
            var aim = new Assault.Aim(attacker, new Cell(4, 69, 0), null);
            var order = aim.order(0.5, 71.5, 0.5, part -> false, false, false);
            WaveAssault.navigate(navigation, order, false, Vec3.atBottomCenterOf(target), () -> fail(), () -> false);
        } else {
            pursue(navigation, 4.5, false, false, switched);
        }
        assertNextStep(navigation, switched);
        doReturn(null).when(navigation).createPath(eq(target), anyInt());
        navigation.tick();
        assertNextStep(navigation, switched);
        delayed.set(true);
        navigation.tick();
        assertNextStep(navigation, switched);
    }

    private void assertNextStep(PathNavigation navigation, boolean switched) {
        if (switched) {
            assertNull(navigation.getPath());
        } else {
            assertFalse(navigation.isDone());
            assertEquals(new BlockPos(3, 70, 0), navigation.getPath().getNextNodePos());
        }
    }

    @Test
    void aZombieJustOutsideMeleeReachWalksIntoTheAdjacentCell() {
        var nav = mock(PathNavigation.class, withSettings().defaultAnswer(CALLS_REAL_METHODS)
                .extraInterfaces(NavigationAccess.class));
        var start = new Node(0, 70, 0);
        var target = new BlockPos(1, 70, 0);
        doAnswer(call -> {
            int accuracy = call.getArgument(1);
            var nodes = new ArrayList<>(List.of(start));
            if (start.distanceManhattan(target) > accuracy) nodes.add(new Node(1, 70, 0));
            return new Path(nodes, target, true);
        }).when(nav).createPath(eq(target), anyInt());
        var steps = new ArrayList<Node>();
        doAnswer(call -> {
            Path path = call.getArgument(0);
            steps.add(path.getEndNode());
            return true;
        }).when(nav).moveTo(any(Path.class), anyDouble());
        pursue(nav, 1.99, false, false, false);
        assertEquals(1, steps.getLast().x);
    }
}
