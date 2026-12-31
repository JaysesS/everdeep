package dev.jayse.everdeep.server;

import dev.jayse.everdeep.mixin.NavigationAccess;
import dev.jayse.everdeep.siege.Approach;
import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Builder;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Traps;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuilderWorksTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell brink = new Cell(0, 70, 39);
    private final Cell bank = new Cell(0, 70, 36);
    private final Cell wall = new Cell(0, 70, 34);
    private final Cell stair = new Cell(0, 70, 35);
    private final Set<Cell> bridge = Set.of(new Cell(0, 69, 38), new Cell(0, 69, 37));
    private final UUID id = new UUID(2, 1);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add));
    private final Map<Cell, String> blocks = new HashMap<>();
    private final List<UUID> enemies = new ArrayList<>();
    private final PathNavigation navigation = mock(PathNavigation.class, withSettings().extraInterfaces(NavigationAccess.class));
    private final WallBlocks materials = mock(WallBlocks.class);
    private final SiegeWalls walls = new SiegeWalls(mock(Level.class), materials, List::of);
    private final Builder.Ground terrain = new Builder.Ground() {
        public boolean support(Cell part) { return blocks.containsKey(part) && !"minecraft:lava".equals(blocks.get(part)); }
        public boolean clear(Cell part) { return !blocks.containsKey(part); }
        public boolean replaceable(Cell part) {
            return BuilderTerrain.canReplace(clear(part),
                    "minecraft:lava".equals(blocks.get(part)) ? LiquidBlock.class : Block.class);
        }
        public boolean place(Cell part) {
            if (!replaceable(part)) return false;
            blocks.put(part, Builder.BLOCK_ID);
            return true;
        }
    };
    private final Approach.Ground walking = new Approach.Ground() {
        public List<Cell> steps(Cell from) { return List.of(); }
        public List<Cell> barriers(Cell from, Cell ahead) {
            assertEquals(wall, ahead);
            return List.of(wall, new Cell(0, 71, 34));
        }
    };
    private SiegeData data;

    @BeforeEach
    void invade() {
        for (var part : List.of(new Cell(0, 69, 39), new Cell(0, 69, 36), wall, new Cell(0, 71, 34))) {
            blocks.put(part, "test:stone");
            when(materials.material(SiegeData.pos(part))).thenReturn(new Breach.Block("test:stone", 80));
        }
        var wave = Wave.announce(6, team.size(), core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        data = new SiegeData(siege);
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> {
            var enemy = group.builder() ? id : new UUID(3, enemies.size());
            enemies.add(enemy);
            return enemy;
        }));
    }

    private AssaultPath.CrossingPath cross(Cell from, Cell obstacle, Cell target, long tick) {
        var siege = data.siege();
        var way = new Approach(new Assault(id, from.x() + 0.5, from.y(), from.z() + 0.5), core, from, obstacle, 4);
        var proposed = siege.builder().orElseThrow().plan(way, terrain).orElseThrow();
        var survey = way.survey(walking, part -> true, Traps.NONE, proposed);
        var choice = siege.routes(tick, List.of(survey), walls).get(id);
        assertEquals(proposed, choice);
        clearInvocations(navigation);
        assertTrue(new AssaultPath().cross(navigation, data, tick, way, choice, terrain));
        var paths = ArgumentCaptor.forClass(Path.class);
        verify(navigation).moveTo(paths.capture(), eq(1.0));
        var path = assertInstanceOf(AssaultPath.CrossingPath.class, paths.getValue());
        assertTrue(path.usable(terrain));
        assertEquals(SiegeData.pos(target), path.getTarget());
        assertEquals(choice.steps().size(), path.getNodeCount());
        for (int i = 0; i < path.getNodeCount(); i++) {
            assertEquals(PathType.WALKABLE, path.getNode(i).type);
            assertEquals(SiegeData.pos(choice.steps().get(i)), path.getNodePos(i));
            assertTrue(blocks.containsKey(SiegeData.cell(path.getNodePos(i).below())));
        }
        assertTrue(data.isDirty());
        return path;
    }

    @Test
    void loweringTheCeilingCancelsOnlyJumpsStillAhead() {
        var path = cross(bank, wall, new Cell(0, 72, 34), CoreAttack.INTERVAL);
        var firstJump = new Cell(0, 72, 36);
        var secondJump = new Cell(0, 73, 35);
        blocks.put(secondJump, "test:ceiling");
        assertFalse(path.usable(terrain));
        blocks.remove(secondJump);
        blocks.put(firstJump, "test:ceiling");
        assertFalse(path.usable(terrain));
        path.advance();
        assertTrue(path.usable(terrain));
        blocks.put(secondJump, "test:ceiling");
        assertFalse(path.usable(terrain));
        blocks.remove(secondJump);
        assertTrue(path.usable(terrain));
    }

    private void lose() {
        team.forEach(player -> assertTrue(data.siege().defenderDied(player.id())));
        long battle = data.siege().battleId();
        assertEquals(Siege.Outcome.DEFEAT, data.finishBattle(battle, team, blocks::remove, (pos, assets) ->
                assets.removeWorks(blocks::get, blocks::remove)));
        assertFalse(blocks.containsValue(Builder.BLOCK_ID));
        assertEquals(Siege.Stage.DEFEAT, left.getLast().view().stage());
        assertEquals(left.getLast(), right.getLast());
    }

    @Test
    void anInterruptedBridgeConsumesOnlyPlacedSupportsAndDoesNotSendTheMobIntoTheGap() {
        var way = new Approach(new Assault(id, 0.5, 70, 39.5), core, brink, null, 4);
        var builder = data.siege().builder().orElseThrow();
        var choice = builder.plan(way, terrain).orElseThrow();
        var interrupted = mock(Builder.Ground.class, org.mockito.AdditionalAnswers.delegatesTo(terrain));
        doReturn(false).when(interrupted).place(choice.construction().getLast());
        assertFalse(new AssaultPath().cross(navigation, data, CoreAttack.INTERVAL, way, choice, interrupted));
        verify(navigation, never()).moveTo(any(Path.class), anyDouble());
        assertEquals(builder.supply() - 1, data.siege().builder().orElseThrow().supply());
        assertEquals(Map.of(choice.construction().getFirst(), Builder.BLOCK_ID),
                data.siege().view().orElseThrow().assets().builderWorks());
        lose();
    }

    @Test
    void defeatInTheSameTickAlsoRemovesTheNewestBridgeOutsideTheBase() {
        cross(brink, null, bank, CoreAttack.INTERVAL);
        assertEquals(bridge, data.siege().view().orElseThrow().assets().builderWorks().keySet());
        lose();
    }

    @Test
    void bothCrossingsSurviveVictoryThenOnlyTheBridgeSurvivesDismantlingUntilDefeat() {
        bridge.forEach(cell -> blocks.put(cell, "minecraft:lava"));
        var adjacent = new Cell(1, 69, 37);
        blocks.put(adjacent, "minecraft:lava");
        int initial = data.siege().builder().orElseThrow().supply();
        long tick = CoreAttack.INTERVAL;
        cross(brink, null, bank, tick);
        assertEquals("minecraft:lava", blocks.get(adjacent));
        bridge.forEach(cell -> assertEquals(Builder.BLOCK_ID, blocks.get(cell)));
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(initial - bridge.size(), data.siege().builder().orElseThrow().supply());
        var next = new Approach(new Assault(id, 0.5, 70, 36.5), core, bank, wall, 4);
        var route = data.siege().builder().orElseThrow().plan(next, terrain).orElseThrow();
        assertFalse(data.siege().build(tick + CoreAttack.INTERVAL, next, route, terrain));
        assertTrue(data.siege().resume(team.getFirst().id(), data.siege().battleId(), team));
        assertFalse(data.siege().build(tick, next, route, terrain));
        cross(bank, wall, new Cell(0, 72, 34), tick + CoreAttack.INTERVAL);
        for (var enemy : enemies) assertTrue(data.siege().enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, data.finishBattle(data.siege().battleId(), team, part -> fail(),
                (pos, assets) -> fail()));
        assertEquals(left.getLast(), right.getLast());
        var works = left.getLast().view().assets().builderWorks();
        assertEquals(bridge.size() + 1, works.size());
        for (var cell : bridge) assertEquals(Builder.BLOCK_ID, blocks.get(cell));
        assertEquals(Builder.BLOCK_ID, blocks.remove(stair));
        data.setDirty(false);
        walls.changed(data, stair);
        assertTrue(data.isDirty());
        blocks.put(stair, "test:player_block");
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        data.siege().advanceVote(data.siege().view().orElseThrow().ticksLeft(), team, bound -> 0);
        var following = data.siege().view().orElseThrow();
        assertEquals(bridge, following.assets().builderWorks().keySet());
        assertTrue(data.siege().renewMine(Set.of(), List.of(), nextMine -> MiningRecoveryTest.readyPlatform(core)));
        assertTrue(data.siege().advance(following.ticksLeft(), team));
        assertEquals(bridge, left.getLast().view().assets().builderWorks().keySet());
        assertEquals(left.getLast(), right.getLast());
        lose();
        assertEquals("test:player_block", blocks.get(stair));
    }
}
