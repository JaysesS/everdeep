package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Construction;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Route;
import dev.jayse.everdeep.siege.Research.Technology;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.study;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WallRewardTest {
    private final Cell core = new Cell(0, 68, 0);
    private final Cell original = new Cell(6, 68, 0);
    private final Cell added = new Cell(7, 68, 0);
    private final Cell natural = new Cell(8, 68, 0);
    private final Cell edge = new Cell(32, 68, 0);
    private final Cell outside = new Cell(32, 69, 0);
    private final Breach.Block stone = Breach.Block.of("minecraft:stone", 1.5F);
    private Construction marks = new Construction();
    private final List<Participant> team = List.of(
            new Participant(new UUID(4, 1), Siege.Dimension.OVERWORLD, true, false, n -> {}),
            new Participant(new UUID(4, 2), Siege.Dimension.OVERWORLD, true, false, n -> {}));
    private final Wave.Planner planner = new Wave.Planner(n -> 0, c -> c, (x, z) -> true, c -> null, n -> n - 1, n -> n - 1);
    private SiegeData data = new SiegeData(new Siege(planner,
            Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, planner))));

    private List<UUID> fight() {
        var siege = data.siege();
        if (siege.expeditions().changing()) {
            assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(core)));
        }
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(siege.battleId(), enemies.size() + 1));
            return enemies.getLast();
        }));
        return enemies;
    }

    private void reinforce(List<UUID> enemies) {
        var siege = data.siege();
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, data.finishBattle(siege.battleId(), team, c -> fail(), (c, a) -> fail()));
        int wave = siege.view().orElseThrow().wave().number();
        for (var member : team) assertTrue(siege.vote(wave, member.id(), Bonus.WALL, team, n -> fail()));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
    }

    private Breach.Block wall(Cell part, Breach.Block block) {
        return data.siege().wallBlock(part, block, marks.matches(part, block.id()));
    }

    @Test
    void firstModelTwoWallRewardsApplyToOldAndNewMatchingMarksInsideTheSphereOnly() {
        for (var cell : List.of(original, edge, outside)) marks.placed(cell, stone.id());
        assertEquals(30, wall(original, stone).strength());
        reinforce(fight());
        marks.placed(added, stone.id());
        var panel = Breach.Block.of("test:panel", 1.05F);
        var extra = new Cell(8, 68, 1);
        marks.placed(extra, panel.id());
        assertEquals(21, panel.strength());
        assertEquals(24, wall(extra, panel).strength());
        for (var part : List.of(original, added, edge)) assertEquals(33, wall(part, stone).strength());
        assertEquals(30, wall(natural, stone).strength());
        assertEquals(30, wall(outside, stone).strength());
        assertEquals(21, wall(original, panel).strength());
        reinforce(fight());
        assertEquals(26, wall(extra, panel).strength());
        for (var part : List.of(original, added, edge)) assertEquals(36, wall(part, stone).strength());
        assertEquals(30, wall(natural, stone).strength());
        assertEquals(30, wall(outside, stone).strength());
        var obsidian = Breach.Block.of("minecraft:obsidian", 50);
        marks.placed(added, obsidian.id());
        assertEquals(240, wall(added, obsidian).strength());
        var bedrock = Breach.Block.of("minecraft:bedrock", -1);
        marks.placed(added, bedrock.id());
        assertEquals(0, wall(added, bedrock).strength());
        var thin = Breach.Block.of("test:thin", 0.31F);
        marks.placed(added, thin.id());
        assertEquals(7, thin.strength());
        assertEquals(9, wall(added, thin).strength());
        var hard = new Breach.Block("test:hard", Integer.MAX_VALUE);
        marks.placed(added, hard.id());
        assertEquals(Integer.MAX_VALUE, wall(added, hard).strength());
        fight();
        var siege = data.siege();
        for (var player : team) assertTrue(siege.defenderDied(player));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertEquals(30, wall(original, stone).strength());
    }

    private final Set<Cell> standing = new HashSet<>(List.of(original, natural, edge, outside));
    private final Map<Cell, Integer> left = new HashMap<>();
    private final Map<Cell, Integer> right = new HashMap<>();

    private SiegeWalls.Viewer viewer(int x, Map<Cell, Integer> progress) {
        return new SiegeWalls.Viewer(new Vec3(x, 68, 0), packet ->
                progress.put(SiegeData.cell(packet.getPos()), packet.getProgress()));
    }

    private SiegeWalls walls() {
        return data.walls(() -> {
            var level = mock(Level.class);
            var blocks = mock(WallBlocks.class);
            when(level.isLoaded(any(BlockPos.class))).thenReturn(true);
            when(level.destroyBlock(any(BlockPos.class), eq(false))).thenAnswer(call -> {
                var cell = SiegeData.cell(call.getArgument(0));
                marks.replaced(cell);
                return standing.remove(cell);
            });
            when(blocks.material(any())).thenAnswer(call -> {
                var cell = SiegeData.cell(call.getArgument(0));
                return standing.contains(cell) ? wall(cell, stone) : null;
            });
            return new SiegeWalls(level, blocks, () -> List.of(viewer(4, left), viewer(20, right)));
        });
    }

    private void restart() {
        var storage = new ConstructionStorage();
        marks = storage.read(null, storage.write(marks, null), null);
        data = SiegeData.load(data.save(new CompoundTag(), null), planner);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        for (var player : team) data.onJoin(player, team);
        assertTrue(siege.resume(team.getFirst().id(), siege.battleId(), team));
        left.clear();
        right.clear();
        walls().refresh(data);
    }

    @ParameterizedTest
    @CsvSource({"1,33,7", "2,36,8"})
    void firstModelBothPlayersSeeReinforcedStoneBreakLaterEvenAfterReload(
            int rewards, int strength, int lastHit) {
        for (var part : List.of(original, edge, outside)) marks.placed(part, stone.id());
        for (int i = 0; i < rewards; i++) reinforce(fight());
        standing.add(added);
        marks.placed(added, stone.id());
        var enemies = fight();
        var blows = new ArrayList<Breach.Blow>();
        for (var part : List.of(original, added, natural, edge, outside)) {
            blows.add(new Breach.Blow(enemies.get(blows.size()), part));
        }
        for (int hit = 1; hit <= lastHit; hit++) {
            long tick = (long) hit * CoreAttack.INTERVAL;
            assertTrue(data.siege().breach(tick, blows, walls()));
            if (hit == 3) {
                var half = Map.of(original, 4, added, 4, natural, 5, edge, 4, outside, 5);
                assertEquals(half, left);
                assertEquals(half, right);
                restart();
                assertEquals(half, left);
                assertEquals(half, right);
                assertFalse(data.siege().breach(tick, blows, walls()));
                for (var part : List.of(original, added, edge)) {
                    assertEquals(strength - 15, data.siege().remaining(part, walls().block(part)));
                }
            }
            if (hit == 6) {
                assertEquals(Set.of(original, added, edge), standing);
                assertEquals(-1, left.get(natural));
                assertEquals(-1, left.get(outside));
            }
            for (var part : List.of(original, added, edge)) {
                assertEquals(hit < lastHit, standing.contains(part));
                assertEquals(hit < lastHit ? 10 * hit * 5 / strength : -1, left.get(part));
            }
            assertEquals(left, right);
        }
        assertTrue(standing.isEmpty());
        assertTrue(data.siege().breaches().isEmpty());
    }

    @Test
    void firstModelEnemyReconsidersTheDetourAfterDamageAndAfterReplacement() {
        marks.placed(original, stone.id());
        var direct = new Route(List.of(), List.of(original), 0);
        var detour = new Route(List.of(natural), List.of(), 6.2);
        var paths = List.of(direct, detour);
        var first = fight();
        assertEquals(direct, choose(first.getFirst(), paths, 20));
        reinforce(first);
        var second = fight();
        var enemy = second.getFirst();
        assertEquals(detour, choose(enemy, paths, 20));
        assertTrue(data.siege().breach(20, List.of(new Breach.Blow(enemy, original)), walls()));
        assertEquals(direct, choose(enemy, paths, 40));
        walls().changed(data, original);
        marks.replaced(original);
        assertEquals(-1, left.get(original));
        assertEquals(direct, choose(enemy, paths, 40));
        marks.placed(original, stone.id());
        assertEquals(detour, choose(enemy, paths, 40));
        assertTrue(data.siege().breach(40, List.of(new Breach.Blow(enemy, original)), walls()));
        reinforce(second);
        assertEquals(-1, left.get(original));
        assertEquals(left, right);
        assertEquals(36, data.siege().remaining(original, walls().block(original)));
        assertEquals(36, walls().block(original).strength());
    }

    private Route choose(UUID id, List<Route> paths, long tick) {
        var mob = new Assault(id, original.x() + 1.5, original.y(), original.z() + 0.5);
        var options = new Route.Options(mob, paths, Map.of(), cell -> true);
        return data.siege().routes(tick, List.of(options), walls()).get(id);
    }

    @Test
    void movingTheMarkOutsideTheBaseRemovesOnlyTheBonus() {
        marks.placed(edge, stone.id());
        reinforce(fight());
        var stronger = walls().block(edge);
        assertTrue(stronger.strength() > stone.strength());
        assertTrue(marks.push(edge, stone.id(), marks, outside));
        assertTrue(marks.matches(outside, stone.id()));
        assertEquals(stone, walls().block(outside));
        assertEquals(stone, walls().block(edge));
        assertTrue(marks.push(outside, stone.id(), marks, edge));
        assertEquals(stronger, walls().block(edge));
    }

    @Test
    void firstModelDamageFromBeforeWallRewardsWereAppliedSurvivesTheUpgrade() {
        marks.placed(original, stone.id());
        reinforce(fight());
        var enemy = fight().getFirst();
        var blows = List.of(new Breach.Blow(enemy, original));
        // Earlier saves counted the vote but still used the unreinforced stone for the fight.
        var oldWalls = mock(Breach.World.class);
        when(oldWalls.block(original)).thenReturn(stone);
        for (long tick = 20; tick <= 60; tick += 20) assertTrue(data.siege().breach(tick, blows, oldWalls));
        assertEquals(15, data.siege().remaining(original, stone));
        restart();
        assertEquals(18, data.siege().remaining(original, walls().block(original)));
        assertEquals(4, left.get(original));
        assertEquals(left, right);
        restart();
        assertEquals(18, data.siege().remaining(original, walls().block(original)));
        assertTrue(data.siege().breach(80, blows, walls()));
        restart();
        assertEquals(13, data.siege().remaining(original, walls().block(original)));
        assertEquals(6, left.get(original));
        assertEquals(left, right);
    }

    @Test
    void firstModelFortificationStacksWithWallRewardAndBothPlayersSeeTheSameCracks() {
        data = new SiegeData(new Siege(planner, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, planner)),
                2, new Siege.History(1, 0, 0, 0, Set.of(), 2), Set.of()));
        marks.placed(original, stone.id());
        assertEquals(30, wall(original, stone).strength());
        study(data.siege(), team, Technology.FORTIFICATION);
        assertEquals(1000, data.siege().view().orElseThrow().maxHealth());
        assertEquals(33, wall(original, stone).strength());
        assertEquals(30, wall(natural, stone).strength());
        reinforce(fight());
        study(data.siege(), team, Technology.STRONG_SHELL);
        restart();
        assertEquals(1100, data.siege().view().orElseThrow().maxHealth());
        assertEquals(36, wall(original, stone).strength());
        var panel = new Breach.Block("test:panel", 21);
        marks.placed(added, panel.id());
        assertEquals(26, wall(added, panel).strength());
        var blows = List.of(new Breach.Blow(fight().getFirst(), original));
        for (int hit = 1; hit <= 8; hit++) {
            long tick = (long) hit * CoreAttack.INTERVAL;
            assertTrue(data.siege().breach(tick, blows, walls()));
            if (hit == 4) restart();
            assertEquals(hit < 8, standing.contains(original));
            assertEquals(hit < 8 ? hit * 50 / 36 : -1, left.get(original));
            assertEquals(left, right);
        }
    }

    @Test
    void firstModelBothDoorHalvesShareOneReinforcedBaseAtTheBoundary() {
        var door = Breach.Block.of("minecraft:oak_door", 3);
        marks.placed(edge, door.id());
        marks.placed(outside, door.id());
        reinforce(fight());
        var enemies = fight();
        var blocks = mock(WallBlocks.class);
        when(blocks.upperDoor(SiegeData.pos(outside))).thenReturn(true);
        when(blocks.material(SiegeData.pos(edge))).thenReturn(wall(edge, door));
        when(blocks.material(SiegeData.pos(outside))).thenReturn(wall(outside, door));
        var doors = new SiegeWalls(mock(Level.class), blocks, () -> List.of(viewer(4, left), viewer(20, right)));
        var blows = List.of(new Breach.Blow(enemies.get(0), edge), new Breach.Blow(enemies.get(1), outside));
        for (long tick = 20; tick <= 60; tick += 20) assertTrue(data.siege().breach(tick, blows, doors));
        assertEquals(36, data.siege().remaining(edge, doors.block(edge)));
        assertEquals(Set.of(edge), data.siege().breaches().keySet());
        assertEquals(Map.of(edge, 4, outside, 4), left);
        assertEquals(left, right);
    }
}
