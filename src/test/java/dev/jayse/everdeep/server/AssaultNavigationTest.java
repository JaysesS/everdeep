package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.ClimberAccess;
import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AssaultNavigationTest {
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
        WaveAssault.navigate(navigation, order, switched, new Vec3(targetX, 70, 0.5), () -> fail());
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
    @ValueSource(booleans = {true, false})
    void aJumpKeepsTheOldRouteOnlyWhenStillChasingTheSameDefender(boolean switched) {
        var navigation = mock(PathNavigation.class, withSettings().defaultAnswer(CALLS_REAL_METHODS)
                .extraInterfaces(NavigationAccess.class));
        var destination = new BlockPos(4, 70, 0);
        var path = new Path(List.of(new Node(4, 70, 0)), destination, true);
        // Seed the current path without asking the mock for block states.
        path.advance();
        navigation.moveTo(path, 1);
        path.setNextNodeIndex(0);
        assertFalse(navigation.isDone());
        doReturn(null).when(navigation).createPath(eq(destination), anyInt());
        pursue(navigation, 4.5, false, false, switched);
        assertEquals(switched, navigation.isDone());
        if (!switched) assertEquals(destination, navigation.getPath().getTarget());
    }

    @Test
    void aRecalculationQueuedBeforeAJumpCannotEraseTheRouteOnTheFollowingTick() {
        var navigation = mock(PathNavigation.class, withSettings().defaultAnswer(CALLS_REAL_METHODS)
                .extraInterfaces(NavigationAccess.class));
        var target = new BlockPos(4, 70, 0);
        var path = new Path(List.of(new Node(4, 70, 0)), target, true);
        path.advance();
        navigation.moveTo(path, 1);
        path.setNextNodeIndex(0);
        var delayed = new AtomicBoolean(true);
        var destination = new AtomicReference<>(target);
        doAnswer(call -> {
            delayed.set(call.getArgument(0));
            return null;
        }).when((NavigationAccess) navigation).everdeep$delayed(anyBoolean());
        doAnswer(call -> {
            destination.set(call.getArgument(0));
            return null;
        }).when((NavigationAccess) navigation).everdeep$destination(any());
        doReturn(null).when(navigation).createPath(eq(target), anyInt());
        // A pending vanilla recomputation clears the route before attempting to replace it.
        doAnswer(call -> {
            if (delayed.get() && destination.get() != null) {
                navigation.stop();
                navigation.moveTo(navigation.createPath(destination.get(), 0), 1);
            }
            return null;
        }).when(navigation).tick();
        pursue(navigation, 4.5, false, false, false);
        assertSame(path, navigation.getPath());
        navigation.tick();
        assertSame(path, navigation.getPath());
        delayed.set(true);
        navigation.tick();
        assertSame(path, navigation.getPath());
    }

    @Test
    void aZombieJustOutsideMeleeReachWalksIntoTheAdjacentCell() {
        var nav = mock(PathNavigation.class, CALLS_REAL_METHODS);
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
