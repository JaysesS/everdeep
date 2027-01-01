package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.dryGround;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InvasionPortalTest {
    private final Cell core = new Cell(-12, 72, 0);
    private final Cell north = new Cell(-12, 72, -48);
    private final List<Wave> notices = new ArrayList<>();
    private final List<Wave> underground = new ArrayList<>();
    private final List<Participant> team = List.of(
            defender(1, Siege.Dimension.OVERWORLD, notices),
            defender(2, Siege.Dimension.MINING, underground));
    private final List<Cell> openings = new ArrayList<>();
    private final List<Cell> arrivals = new ArrayList<>();

    private Participant defender(int id, Siege.Dimension world, List<Wave> announcements) {
        return new Participant(new UUID(1, id), world, true, false, notice -> {
            if (notice.announcement()) announcements.add(notice.view().wave());
        });
    }

    private static final BiPredicate<Integer, Integer> LOADED = (x, z) -> true;

    private SiegeData place(Function<Cell, Cell> surface) {
        return place(surface, LOADED);
    }

    private SiegeData place(Function<Cell, Cell> surface, BiPredicate<Integer, Integer> loaded) {
        var data = new SiegeData(dryGround(bound -> 0, surface, loaded));
        var target = new Siege.Target(core, new Cell(-12, 71, 0));
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, team));
        assertEquals(1, notices.size());
        assertEquals(notices, underground);
        return data;
    }

    private boolean deploy(Siege siege) {
        return siege.deploy(openings::add, (group, feet) -> {
            assertEquals(notices.getFirst().groups().getFirst(), group);
            arrivals.add(feet);
            return new UUID(2, arrivals.size());
        });
    }

    @Test
    void planningBeforeTheChunkTicketsUsesTheRealFloorHeight() {
        var world = mock(Level.class);
        var border = mock(WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
        when(border.isWithinBounds(any(AABB.class))).thenReturn(true);
        var column = new BlockPos(-12, 72, -49);
        var floor = column.atY(86);
        var map = Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
        when(world.getHeightmapPos(map, column)).thenReturn(column.atY(-64));
        var chunk = mock(LevelChunk.class);
        when(world.getChunkAt(column)).thenReturn(chunk);
        when(chunk.getHeight(map, 4, 15)).thenReturn(86);
        when(world.isInWorldBounds(floor)).thenReturn(true);
        when(world.isInWorldBounds(floor.above(2))).thenReturn(true);
        when(world.noCollision(any(AABB.class))).thenReturn(true);
        when(world.isUnobstructed(isNull(), any(VoxelShape.class))).thenReturn(true);
        var target = SiegeData.cell(column);
        assertNull(WaveAttack.surface(world, target));
        when(world.isStateAtPosition(eq(floor), any())).thenReturn(true);
        assertEquals(SiegeData.cell(floor.above()), WaveAttack.surface(world, target));
        for (var wet : List.of(floor, floor.above(), floor.above().east(), floor.above(2).north())) {
            var lava = new AABB(wet);
            when(world.containsAnyLiquid(any(AABB.class))).thenAnswer(call -> lava.intersects(call.getArgument(0, AABB.class)));
            assertNull(WaveAttack.surface(world, target));
        }
        when(world.containsAnyLiquid(any(AABB.class))).thenReturn(false);
        when(world.noCollision(any(AABB.class))).thenReturn(false);
        assertNull(WaveAttack.surface(world, target));
        when(world.noCollision(any(AABB.class))).thenReturn(true);
        // A dead mob blocks building until its removal although isAlive() is already false.
        when(world.isUnobstructed(isNull(), any(VoxelShape.class))).thenReturn(false);
        assertNull(WaveAttack.surface(world, target));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void resumeWaitsForEntitiesOnEitherSideOfTheChunkEdge(int offset) {
        var ledge = new Cell(core.x(), core.y(), core.z() - Siege.DEFENCE_RADIUS);
        var data = place(column -> column.equals(ledge) ? ledge : null);
        assertEquals(ledge, notices.getFirst().portal());
        var floor = new ArrayList<>(List.of(ledge));
        var loading = new ArrayList<Cell>();
        var planner = dryGround(n -> fail("no redraw"), point -> floor.contains(point) ? point : null,
                (x, z) -> loading.stream().noneMatch(p -> x == (p.x() >> 4) && z == (p.z() >> 4)));
        var active = SiegeData.load(data.save(new CompoundTag(), null), planner);
        var siege = active.siege();
        assertTrue(siege.advance(notices.getFirst().preparationTicks(), team));
        assertTrue(deploy(siege));
        assertEquals(List.of(ledge), arrivals);
        active.onLogout(team.getFirst(), List.of(team.getLast()), () -> {});
        active.onLogout(team.getLast(), List.of(), () -> {});
        loading.add(new Cell(ledge.x(), ledge.y(), ledge.z() + offset));
        var restored = SiegeData.load(active.save(new CompoundTag(), null), planner);
        var resumed = restored.siege();
        assertTrue(resumed.paused());
        var distant = List.of(team.getLast());
        restored.onJoin(distant.getFirst());
        assertTrue(resumed.resume(distant.getFirst().id(), resumed.battleId(), distant));
        assertFalse(deploy(resumed));
        assertEquals(1, resumed.view().orElseThrow().deployed());
        loading.clear();
        floor.clear(); // The saved enemy is now visible on the ledge.
        assertFalse(deploy(resumed));
        var nearby = new Cell(ledge.x() + 2, ledge.y(), ledge.z() + 1);
        floor.add(nearby);
        assertTrue(deploy(resumed));
        assertEquals(List.of(ledge, nearby), arrivals);
        assertEquals(List.of(ledge, nearby), openings);
    }

    @Test
    void planningUsesAClearLedgeOverOneWhoseEntitiesAreStillLoading() {
        var south = new Cell(core.x(), core.y(), -north.z());
        var data = place(point -> point.equals(north) || point.equals(south) ? point : null,
                (x, z) -> z != (north.z() >> 4));
        var announced = notices.getFirst();
        assertEquals(south, announced.portal());
        assertEquals(Wave.From.SOUTH, announced.groups().getFirst().direction());
        var restored = SiegeData.load(data.save(new CompoundTag(), null),
                dryGround(n -> fail(), point -> point.equals(south) ? point : null, LOADED));
        assertTrue(restored.siege().advance(announced.preparationTicks(), team));
        assertTrue(deploy(restored.siege()));
        assertEquals(List.of(south), arrivals);
    }

    @Test
    void noConfirmedGroundYetLeavesTheCoreAndTheDrawUntouched() {
        var target = new Siege.Target(core, new Cell(-12, 71, 0));
        var ready = new AtomicBoolean();
        var site = mock(Siege.Site.class);
        when(site.freeAndSupported(any())).thenReturn(true);
        when(site.install(any())).thenReturn(true);
        var siege = new Siege(dryGround(n -> {
            assertTrue(ready.get());
            return 0;
        }, column -> column.equals(north) ? column : null, (x, z) -> ready.get() || z != (north.z() >> 4) - 1));
        assertEquals(Siege.Placement.PREVIEW, siege.placeCore(target, Siege.Dimension.OVERWORLD, false, null, site, team));
        assertEquals(Siege.Placement.LOADING, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, team));
        verify(site, never()).install(any());
        assertTrue(siege.view().isEmpty());
        assertTrue(notices.isEmpty());
        assertTrue(underground.isEmpty());
        ready.set(true);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, team));
        verify(site).install(any());
        assertEquals(north, notices.getFirst().portal());
        assertEquals(notices, underground);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void loadingAfterTheVotePreservesTheResultAcrossRestartWithoutPromisingASide(boolean timedOut) {
        var voter = team.getFirst().id();
        var previous = place(point -> point).siege().view().orElseThrow().wave();
        notices.clear();
        underground.clear();
        var choice = new Siege.View(core, 1000, previous, 20, Siege.Stage.REWARD, Set.of(voter),
                Set.of(), previous.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        var waiting = dryGround(n -> fail("no wave draw until ground is confirmed"),
                point -> point, (x, z) -> false);
        var siege = new Siege(waiting, choice, 2);
        if (timedOut) {
            siege.advanceVote(20, team, n -> choice.rewards().options().indexOf(WaveRewards.Bonus.CORE));
        } else {
            assertTrue(siege.vote(1, voter, WaveRewards.Bonus.CORE, team, n -> fail()));
        }
        assertFalse(siege.vote(1, voter, WaveRewards.Bonus.HEART, team, n -> fail()));
        siege.advanceVote(20, team, n -> fail());
        var closed = siege.view().orElseThrow();
        assertEquals(1, closed.rewards().count(WaveRewards.Bonus.CORE));
        assertEquals(Siege.Admission.VICTOR, closed.admission(voter));
        var packets = new ArrayList<RewardPackets.Choice>();
        RewardPackets.update(voter, siege.battleId(), closed, false, packets::add);
        assertEquals(1, packets.size());
        assertTrue(packets.getFirst().options().isEmpty());
        assertTrue(notices.isEmpty());
        assertTrue(underground.isEmpty());
        var east = new Cell(core.x() + 40, core.y(), core.z());
        var restored = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null),
                dryGround(n -> 0, point -> point.equals(east) ? point : null, LOADED)).siege();
        restored.advanceVote(1, team, n -> fail());
        restored.advanceVote(1, team, n -> fail());
        var preparation = restored.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, preparation.stage());
        assertEquals(2, preparation.wave().number());
        assertEquals(east, preparation.wave().portal());
        assertEquals(closed.health(), preparation.health());
        assertEquals(closed.rewards(), preparation.rewards());
        assertEquals(List.of(preparation.wave()), notices);
        assertEquals(notices, underground);
    }

    @Test
    void aFullyExploredVoidKeepsThePromisedSideUntilSupportAppears() {
        var data = place(point -> null);
        var wave = notices.getFirst();
        assertNull(wave.portal());
        assertEquals(Wave.From.NORTH, wave.groups().getFirst().direction());
        var restored = SiegeData.load(data.save(new CompoundTag(), null),
                dryGround(n -> fail(), point -> point.equals(north) ? point : null, LOADED));
        assertTrue(restored.siege().advance(wave.preparationTicks(), team));
        assertTrue(deploy(restored.siege()));
        assertEquals(List.of(north), arrivals);
    }

    @Test
    void firstModelSelectsGroundFortyEightBlocksAway() {
        place(column -> column);
        assertEquals(north, notices.getFirst().portal());
    }

    @Test
    void onLevelGroundBothWorldsKnowTheSideBeforeOnePortalReleasesTheWholeGroup() {
        var siege = place(column -> column).siege();
        var wave = notices.getFirst();
        assertEquals(Wave.From.NORTH, wave.groups().getFirst().direction());
        assertFalse(deploy(siege));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(List.of(wave, wave), notices);
        assertEquals(notices, underground);
        assertTrue(deploy(siege));
        assertFalse(deploy(siege));
        assertEquals(List.of(wave.portal()), openings);
        assertEquals(wave.portal(), arrivals.getFirst());
        assertEquals(wave.count(), arrivals.stream().distinct().count());
        assertTrue(arrivals.stream().allMatch(pos -> pos.z() < -Siege.BASE_RADIUS));
    }

    @ParameterizedTest
    @CsvSource({"36,15,EAST", "-60,15,WEST", "3,48,SOUTH", "3,-48,NORTH"})
    void beyondAGapTheSelectedSurfaceSurvivesLoadingAndReleasesFromThatSide(int x, int z, Wave.From side) {
        var ledge = new Cell(x, 97, z);
        Function<Cell, Cell> surface = column -> column.x() == x && column.z() == z ? ledge : null;
        var data = place(surface);
        var wave = notices.getFirst();
        assertEquals(ledge, wave.portal());
        assertEquals(side, wave.groups().getFirst().direction());
        var checked = new ArrayList<Cell>();
        var loaded = SiegeData.load(data.save(new CompoundTag(), null),
                dryGround(n -> fail("no redraw"), column -> {
                    checked.add(column);
                    return surface.apply(column);
                }, LOADED));
        assertEquals(wave, loaded.siege().view().orElseThrow().wave());
        assertTrue(checked.isEmpty());
        assertTrue(loaded.siege().advance(wave.preparationTicks(), team));
        assertTrue(deploy(loaded.siege()));
        assertEquals(List.of(ledge), openings);
        assertEquals(List.of(ledge), arrivals);
    }

    @Test
    void afterBuildingOverThePortalTheNearestClearExitStaysOnTheAnnouncedSide() {
        var data = place(column -> column);
        var wave = notices.getFirst();
        var original = wave.portal();
        var roof = new Cell(original.x(), original.y() + 13, original.z());
        var nearest = new Cell(original.x() + 2, original.y(), original.z() + 1);
        var farther = new Cell(original.x(), original.y(), original.z() + 3);
        var loaded = SiegeData.load(data.save(new CompoundTag(), null),
                dryGround(n -> fail(), column -> {
                    if (column.equals(original)) return roof;
                    if (column.equals(nearest) || column.equals(farther) || column.z() > 0) return column;
                    return null;
                }, LOADED));
        var siege = loaded.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(List.of(wave, wave), notices);
        assertEquals(notices, underground);
        assertTrue(deploy(siege));
        assertEquals(List.of(nearest), openings);
        assertEquals(List.of(nearest, farther), arrivals);
        assertEquals(2, siege.view().orElseThrow().deployed());
        assertEquals(wave.count(), siege.view().orElseThrow().remaining());
        var again = SiegeData.load(loaded.save(new CompoundTag(), null), dryGround(n -> fail(), p -> p, LOADED));
        assertTrue(deploy(again.siege()));
        assertFalse(deploy(again.siege()));
        assertEquals(wave.count(), arrivals.size());
        assertEquals(wave.count(), again.siege().view().orElseThrow().enemies().size());
    }

    @Test
    void noSupportOnTheAnnouncedSideKeepsTheGroupUntilItCanEnter() {
        var data = place(column -> column);
        var floor = new ArrayList<Cell>();
        var loaded = SiegeData.load(data.save(new CompoundTag(), null),
                dryGround(n -> fail(), column -> column.z() > 0 || floor.contains(column) ? column : null, LOADED));
        var siege = loaded.siege();
        assertTrue(siege.advance(notices.getFirst().preparationTicks(), team));
        assertFalse(deploy(siege));
        assertTrue(openings.isEmpty());
        assertTrue(arrivals.isEmpty());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        var original = notices.getFirst().portal();
        floor.add(original);
        assertTrue(deploy(siege));
        assertEquals(List.of(original), arrivals);
        assertEquals(1, siege.view().orElseThrow().deployed());
    }
}
