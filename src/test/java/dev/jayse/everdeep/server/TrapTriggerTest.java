package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrapTriggerTest {
    private final Cell start = new Cell(0, 70, 7);
    private final Vec3 eye = new Vec3(0.5, 71.74, 7.5);
    private final BlockPos cover = new BlockPos(0, 68, 7);

    private TrapSight sight(BlockPos pos, TrapSight.Block block, boolean hidden) {
        return new TrapSight(Map.of(pos, block)::get, (from, to) -> {
            assertEquals(eye, from);
            assertEquals(block.shape().get().bounds().move(pos).getCenter(), to);
            if (hidden) {
                var hit = AABB.clip(List.of(new AABB(0, 0, 0, 1, 4, 0.125)), from, to, cover);
                assertNotNull(hit);
                return hit;
            }
            return BlockHitResult.miss(to, Direction.SOUTH, pos);
        });
    }

    private TrapSight.Block plate(Class<?> type) {
        return new TrapSight.Block(type, false, false, () -> Shapes.box(0.0625, 0, 0.0625, 0.9375, 0.0625, 0.9375));
    }

    private TrapSight.Block wire(boolean attached, boolean disarmed) {
        return new TrapSight.Block(TripWireBlock.class, attached, disarmed, () -> Shapes.box(0, 0.0625, 0, 1, 0.15625, 1));
    }

    @ParameterizedTest
    @ValueSource(ints = {67, 68, 69, 70, 71, 72})
    void aDescendingArcherCanSeeWiresBetweenHeadAndLandingUnlessAWallBlocksTheRay(int y) {
        var down = new Cell(0, 68, 6);
        var pos = new BlockPos(0, y, 6);
        var step = new Route(List.of(down), List.of(), 8);
        for (boolean hidden : List.of(true, false)) {
            var traps = sight(pos, wire(true, false), hidden).observe(Wave.Enemy.SKELETON, eye);
            assertEquals(!hidden && y >= 68 && y <= 71 ? 12 : 8, traps.from(start).applyAsDouble(step));
        }
    }

    @Test
    void looseAndDisarmedWiresAndButtonsLeaveTheQuickRouteAtEightSeconds() {
        var pos = new BlockPos(0, 70, 6);
        var step = new Route(List.of(SiegeData.cell(pos)), List.of(), 8);
        for (var block : List.of(plate(ButtonBlock.class), wire(false, false), wire(true, true))) {
            var traps = sight(pos, block, false).observe(Wave.Enemy.SKELETON, eye);
            assertEquals(8, traps.from(start).applyAsDouble(step));
        }
    }

    @ParameterizedTest
    @ValueSource(classes = {PressurePlateBlock.class, WeightedPressurePlateBlock.class})
    void twoDefendersShareTheSameBattleAndOnlyTheSkeletonChangesItsActualPath(Class<?> plateType) {
        var core = new Cell(0, 70, 0);
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var left = new ArrayList<Participant.Notice>();
        var right = new ArrayList<Participant.Notice>();
        var team = List.of(new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add),
                new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(Siege.Stage.BATTLE, left.getLast().view().stage());
        assertEquals(left, right);
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var path = new AssaultPath();
        var plate = path.position(new Node(0, 70, 6));
        var corner = path.position(new Node(1, 70, 7));
        var quick = new Route(List.of(plate), List.of(), 8);
        var safe = new Route(List.of(corner), List.of(), 11);
        var enemies = List.of(Wave.Enemy.ZOMBIE, Wave.Enemy.SPIDER, Wave.Enemy.SKELETON);
        for (long tick : List.of(20L, 40L, 60L)) {
            var options = new ArrayList<Route.Options>();
            for (var kind : enemies) {
                var attacker = new Assault(new UUID(2, options.size() + 1), 0.5, 70, 7.5);
                var traps = sight(SiegeData.pos(plate), plate(plateType), tick != 40).observe(kind, eye);
                options.add(new Route.Options(attacker, List.of(quick, safe), Map.of(), cell -> true,
                        traps.from(start)));
            }
            var decisions = siege.routes(tick, options, null);
            assertEquals(3, decisions.size());
            for (int i = 0; i < enemies.size(); i++) {
                var id = options.get(i).mob().enemy();
                var navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
                path.follow(navigation, id, decisions.get(id), hit -> fail());
                var next = tick == 40 && enemies.get(i) == Wave.Enemy.SKELETON ? corner : plate;
                verify(navigation).moveTo(argThat((Path p) -> p.getNextNodePos().equals(SiegeData.pos(next))), eq(1.0));
            }
            assertEquals(1000, siege.view().orElseThrow().health());
        }
    }
}
