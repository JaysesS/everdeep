package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Isolation;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StrandedEnemyTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell exit = new Cell(0, 70, -48);
    private final UUID enemy = new UUID(2, 1);
    private final long tick = CoreAttack.INTERVAL;
    private final Assault walker = new Assault(enemy, 0.5, 70, -8.5);
    private final PathNavigation navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
    private final CompoundTag mob = new CompoundTag();
    private final List<Cell> portals = new ArrayList<>();
    private SiegeData data;
    private Assault.Aim aim;

    @BeforeEach
    void invade() {
        var wave = new Wave(1, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)), exit, 0);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> enemy));
        aim = siege.aim(tick, walker, List.of()).orElseThrow();
        mob.putString("id", "minecraft:zombie");
        mob.putString("Dimension", "minecraft:overworld");
        mob.putUUID("UUID", enemy);
        mob.putFloat("Health", 3.5F);
        move(new Vec3(walker.x(), walker.y(), walker.z()));
        var persistent = new CompoundTag();
        persistent.putLong("everdeep_battle", siege.battleId());
        mob.put("NeoForgeData", persistent);
        data = new SiegeData(siege, ignored -> List.of(
                new WaveRecovery.Live(siege.battleId(), enemy, true, persistent, mob::copy)));
    }

    private void move(Vec3 position) {
        var coordinates = new ListTag();
        for (double value : List.of(position.x, position.y, position.z)) coordinates.add(DoubleTag.valueOf(value));
        mob.put("Pos", coordinates);
    }

    private Isolation.Space inspect(Cell cell) {
        if (cell.x() == 0 && cell.z() == -9 && (cell.y() == 70 || cell.y() == 71)) return Isolation.Space.INTERIOR;
        return Isolation.Space.WALL;
    }

    @Test
    void saveAndRestoreOnlyTheWoundedEnemyAtItsNewPositionWithoutPayingForAKill() {
        var partial = new Path(List.of(new Node(0, 70, -9)), SiegeData.pos(core).above(), false);
        when(navigation.getPath()).thenReturn(partial);
        var stranded = new StrandedEnemy(this::inspect, this::move, portals::add);
        stranded.afterApproach(navigation, data, tick, aim);
        stranded.afterApproach(navigation, data, tick, aim);
        verify(navigation).stop();
        assertTrue(data.isDirty());
        assertEquals(List.of(exit), portals);
        assertEquals(1, data.siege().view().orElseThrow().remaining());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var recovered = new ArrayList<UUID>();
        assertTrue(restored.missing.recover(restored.siege(), new MissingEnemies.World() {
            public boolean present(UUID id) { return false; }
            public boolean ready(String dimension, int x, int z) {
                return dimension.equals("minecraft:overworld") && x == 0 && z == -3;
            }
            public boolean restore(UUID id, CompoundTag snapshot) {
                assertEquals(enemy, snapshot.getUUID("UUID"));
                assertEquals(3.5F, snapshot.getFloat("Health"));
                var pos = snapshot.getList("Pos", Tag.TAG_DOUBLE);
                assertEquals(Vec3.atBottomCenterOf(SiegeData.pos(exit)),
                        new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)));
                return recovered.add(id);
            }
        }));
        assertEquals(List.of(enemy), recovered);
        assertFalse(restored.siege().returnStranded(tick, aim, this::inspect, cell -> fail()));
        assertEquals(1, restored.siege().view().orElseThrow().remaining());
        assertEquals(0, restored.siege().view().orElseThrow().assets().coins());
    }

    @Test
    void aPartialPathInTheOpenIsKeptAndTheNextOrderUsesTheNewGap() {
        var target = SiegeData.pos(core).above();
        var blocked = new Path(List.of(new Node(0, 70, -9), new Node(0, 70, -8)), target, false);
        var open = new Path(List.of(new Node(0, 70, -7), new Node(0, 70, -2)), target, true);
        var current = new AtomicReference<>(blocked);
        when(navigation.getPath()).thenAnswer(call -> current.get());
        when(navigation.moveTo(any(Path.class), eq(1.0))).thenAnswer(call -> {
            current.set(call.getArgument(0));
            return true;
        });
        var destination = Vec3.atBottomCenterOf(target);
        when(navigation.createPath(destination.x, destination.y, destination.z, 1)).thenReturn(blocked, open);
        var stranded = new StrandedEnemy(c -> {
            assertFalse(current.get().canReach(), "a full path to the core needs no inspection");
            return Isolation.Space.ACCESSIBLE;
        }, this::move, portals::add);
        var advance = new WaveAssault.Advance(aim, navigation, destination, () -> true, () -> stranded);
        for (long time : List.of(tick, tick + CoreAttack.INTERVAL)) {
            var orders = new WaveAssault.Orders(data, time);
            advance.issue(orders, aim.order(0.5, 71, -8.5, c -> false, false, false), false, () -> fail(), () -> false);
            orders.follow(mock(Breach.World.class));
            assertSame(time == tick ? blocked : open, current.get());
        }
        verify(navigation, never()).stop();
        assertTrue(portals.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"false,true,false", "true,true,false", "false,true,true", "true,false,false"})
    void aPathToTheRoofOfTheCoreDoesNotProveTheEnemyCanReachIt(boolean barrier, boolean shifted, boolean twoSteps) {
        var trapped = new Assault(enemy, 0.5, 72, twoSteps ? 1.5 : 0.5);
        var target = data.siege().aim(tick, trapped, List.of()).orElseThrow();
        var order = target.order(trapped.x(), 73.74, trapped.z(), part -> false, false, false);
        assertEquals(Assault.Action.ADVANCE, order.action());
        move(new Vec3(trapped.x(), trapped.y(), trapped.z()));
        // A raised destination can be inside the cell. Even without a shift, the
        // starting node alone can be in reach within the pathfinder's tolerance.
        var feet = new Cell(0, 72, 0);
        var nodes = twoSteps ? List.of(new Node(0, 72, 1), new Node(0, 72, 0)) : List.of(new Node(0, 72, 0));
        var path = new Path(nodes, shifted ? SiegeData.pos(feet) : SiegeData.pos(core).above(), true);
        var current = new AtomicReference<Path>();
        var destinations = new ArrayList<Vec3>();
        when(navigation.getPath()).thenAnswer(call -> current.get());
        doAnswer(call -> {
            current.set(null);
            return null;
        }).when(navigation).stop();
        when(navigation.moveTo(anyDouble(), anyDouble(), anyDouble(), anyDouble())).thenAnswer(call -> {
            destinations.add(new Vec3(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
            current.set(path);
            return true;
        });
        var stranded = new StrandedEnemy(cell -> cell.x() == 0 && (cell.z() == 0 || twoSteps && cell.z() == 1)
                && (cell.y() == 72 || cell.y() == 73)
                ? Isolation.Space.INTERIOR : Isolation.Space.WALL, this::move, portals::add);
        var orders = new WaveAssault.Orders(data, tick);
        var walls = mock(Breach.World.class);
        var advance = new WaveAssault.Advance(target, navigation, Vec3.atBottomCenterOf(SiegeData.pos(core).above()),
                () -> true, () -> stranded);
        advance.issue(orders, order, false, () -> fail(), () -> {
            if (!barrier) return false;
            var part = new Cell(0, 72, -1);
            when(walls.block(part)).thenReturn(Breach.Block.of("minecraft:bedrock", -1));
            var breach = new Route(List.of(), List.of(part), 1);
            return orders.consider(new Route.Options(trapped, List.of(breach), Map.of(), c -> false),
                    route -> fail("no opening"));
        });
        orders.follow(walls);
        assertEquals(List.of(Vec3.atBottomCenterOf(SiegeData.pos(core).above())), destinations);
        assertNull(navigation.getPath());
        assertEquals(List.of(exit), portals);
        assertEquals(3.5F, mob.getFloat("Health"));
        assertEquals(1, data.siege().view().orElseThrow().remaining());
    }

    @Test
    void aViableDetourTakesPrecedenceOverReturningToThePortal() {
        var orders = new WaveAssault.Orders(data, tick);
        var path = new Route(List.of(new Cell(1, 70, -9)), List.of(), 1);
        var steps = new ArrayList<Cell>();
        var advance = new WaveAssault.Advance(aim, navigation, Vec3.atBottomCenterOf(SiegeData.pos(core).above()),
                () -> true, () -> new StrandedEnemy(cell -> Isolation.Space.ACCESSIBLE, this::move, portals::add));
        var order = aim.order(walker.x(), 71, walker.z(), c -> false, false, false);
        advance.issue(orders, order, false, () -> fail(), () ->
                orders.consider(new Route.Options(walker, List.of(path), Map.of(), c -> false),
                        route -> steps.addAll(route.steps())));
        orders.follow(mock(Breach.World.class));
        assertEquals(path.steps(), steps);
        assertTrue(portals.isEmpty());
    }
}
