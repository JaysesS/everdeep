package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Traps;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrapTriggerTest {
    @Test
    void onlyExposedPressurePlatesAndArmedWiresWarnTheArcher() {
        for (var plate : List.of(PressurePlateBlock.class, WeightedPressurePlateBlock.class)) {
            assertTrue(WaveAssault.trigger(plate, false, false, () -> true));
            assertFalse(WaveAssault.trigger(plate, false, false, () -> false));
        }
        assertFalse(WaveAssault.trigger(ButtonBlock.class, false, false, () -> fail()));
        assertFalse(WaveAssault.trigger(TripWireBlock.class, false, false, () -> fail()));
        assertFalse(WaveAssault.trigger(TripWireBlock.class, true, true, () -> fail()));
        assertFalse(WaveAssault.trigger(TripWireBlock.class, true, false, () -> false));
        assertTrue(WaveAssault.trigger(TripWireBlock.class, true, false, () -> true));
    }

    @Test
    void twoDefendersShareTheSameBattleAndOnlyTheSkeletonChangesItsActualPath() {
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
                var traps = Traps.forEnemy(kind, cell -> cell.equals(plate)
                        && WaveAssault.trigger(PressurePlateBlock.class, false, false, () -> tick == 40));
                options.add(new Route.Options(attacker, List.of(quick, safe), Map.of(), cell -> true,
                        traps.from(new Cell(0, 70, 7))));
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
