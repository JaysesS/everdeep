package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    private SiegeData place(Function<Cell, Cell> surface) {
        var data = new SiegeData(new Wave.Planner(bound -> 0, surface));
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
        assertEquals(floor.above(), WaveAttack.openSpace(world, SiegeData.cell(column)));
        when(world.containsAnyLiquid(any(AABB.class))).thenReturn(true);
        assertNull(WaveAttack.openSpace(world, SiegeData.cell(column)));
        when(world.containsAnyLiquid(any(AABB.class))).thenReturn(false);
        when(world.noCollision(any(AABB.class))).thenReturn(false);
        assertNull(WaveAttack.openSpace(world, SiegeData.cell(column)));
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
        var data = place(column -> column.x() == x && column.z() == z ? ledge : null);
        var wave = notices.getFirst();
        assertEquals(ledge, wave.portal());
        assertEquals(side, wave.groups().getFirst().direction());
        var checked = new ArrayList<Cell>();
        var loaded = SiegeData.load(data.save(new CompoundTag(), null),
                new Wave.Planner(n -> fail("no redraw"), column -> {
                    checked.add(column);
                    return column.x() == x && column.z() == z ? ledge : null;
                }));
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
        var nearest = new Cell(-10, 72, -47);
        var farther = new Cell(-12, 72, -45);
        var loaded = SiegeData.load(data.save(new CompoundTag(), null),
                new Wave.Planner(n -> fail(), column -> {
                    if (column.equals(north)) return new Cell(-12, 85, -48);
                    if (column.equals(nearest) || column.equals(farther) || column.z() > 0) return column;
                    return null;
                }));
        var siege = loaded.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(List.of(wave, wave), notices);
        assertEquals(notices, underground);
        assertTrue(deploy(siege));
        assertEquals(List.of(nearest), openings);
        assertEquals(List.of(nearest, farther), arrivals);
        assertEquals(2, siege.view().orElseThrow().deployed());
        assertEquals(wave.count(), siege.view().orElseThrow().remaining());
        var again = SiegeData.load(loaded.save(new CompoundTag(), null), new Wave.Planner(n -> fail(), p -> p));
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
                new Wave.Planner(n -> fail(), column -> column.z() > 0 || floor.contains(column) ? column : null));
        var siege = loaded.siege();
        assertTrue(siege.advance(notices.getFirst().preparationTicks(), team));
        assertFalse(deploy(siege));
        assertTrue(openings.isEmpty());
        assertTrue(arrivals.isEmpty());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        floor.add(north);
        assertTrue(deploy(siege));
        assertEquals(List.of(north), arrivals);
        assertEquals(1, siege.view().orElseThrow().deployed());
    }
}
