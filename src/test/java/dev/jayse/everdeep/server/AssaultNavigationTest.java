package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.ClimberAccess;
import dev.jayse.everdeep.mixin.NavigationAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AssaultNavigationTest {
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
        WaveAssault.stop(navigation);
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
        WaveAssault.stop(navigation);
        navigation.tick();
        assertTrue(steps.isEmpty());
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
        doAnswer(call -> {
            Path path = call.getArgument(0);
            return path != null && path.getNodeCount() > 1;
        }).when(nav).moveTo(any(Path.class), anyDouble());
        assertTrue(WaveAssault.pursue(nav, new Vec3(1.99, 70, 0.5)));
    }
}
