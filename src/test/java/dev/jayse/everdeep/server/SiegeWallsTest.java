package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SiegeWallsTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell left = new Cell(-4, 70, -5);
    private final Cell right = new Cell(-3, 70, -5);
    private final Level level = mock(Level.class);
    private final WallBlocks blocks = mock(WallBlocks.class);
    private final SiegeWalls walls = new SiegeWalls(level, blocks, List::of);

    @Test
    void removalSkipsOreAndSecondaryBlockLootButLeavesOrdinaryMiningAlone() {
        var pos = SiegeData.pos(left);
        var secondary = mock(BlockDropsEvent.class);
        when(secondary.getPos()).thenReturn(pos.above());
        var mining = mock(BlockDropsEvent.class);
        var drops = new ArrayList<BlockPos>();
        when(level.destroyBlock(eq(pos), anyBoolean())).thenAnswer(call -> {
            boolean ordinary = call.getArgument(1);
            if (ordinary) drops.add(pos);
            walls.onDrops(ordinary ? mining : secondary);
            return true;
        });
        assertTrue(walls.removeWithoutDrops(left));
        assertTrue(drops.isEmpty());
        verify(secondary).setCanceled(true);
        assertTrue(level.destroyBlock(pos, true));
        assertEquals(List.of(pos), drops);
        verify(mining, never()).setCanceled(true);
    }

    private final HashMap<BlockPos, Supplier<WallBlocks.Support>> standing = new HashMap<>();

    private WallBlocks.Support restingOn(BlockPos pos) {
        return new WallBlocks.Support(standing.containsKey(pos), false, 0, 0);
    }

    private BlockPos placeSupport() {
        var bottom = SiegeData.pos(left);
        standing.put(bottom, () -> new WallBlocks.Support(true, false, 0, 0));
        when(blocks.support(any())).thenAnswer(call -> {
            var state = standing.get((BlockPos) call.getArgument(0));
            return state == null ? null : state.get();
        });
        when(level.destroyBlock(any(), eq(false))).thenAnswer(call -> standing.remove((BlockPos) call.getArgument(0)) != null);
        return bottom;
    }

    @Test
    void unsupportedCactusDoesNotDropOnTheFollowingTick() {
        var bottom = placeSupport();
        standing.put(bottom.above(), () -> restingOn(bottom));
        standing.put(bottom.above(2), () -> restingOn(bottom.above()));
        assertTrue(walls.removeWithoutDrops(left));
        assertTrue(standing.isEmpty());
        verify(level, never()).destroyBlock(any(), eq(true));
    }

    @Test
    void aWeakenedScaffoldDoesNotCollectAnUnrelatedAlreadyUnsupportedBlock() {
        var support = placeSupport();
        var scaffold = support.above();
        var end = scaffold.east();
        var unrelated = scaffold.west();
        int[] distance = {0};
        standing.put(scaffold, () -> new WallBlocks.Support(true, false, distance[0], standing.containsKey(support) ? 0 : 6));
        standing.put(end, () -> new WallBlocks.Support(distance[0] < 6, false, 1, distance[0] + 1));
        standing.put(unrelated, () -> new WallBlocks.Support(false, false, 7, 7));
        doAnswer(call -> {
            distance[0] = call.getArgument(1);
            return null;
        }).when(blocks).setDistance(eq(scaffold), anyInt());
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(6, distance[0]);
        assertEquals(Set.of(scaffold, unrelated), standing.keySet());
    }

    @Test
    void aPistonBaseRemovedWithItsHeadCanLeaveScaffoldingUnsupported() {
        var head = placeSupport();
        var base = head.above();
        var scaffold = base.above();
        standing.put(base, () -> new WallBlocks.Support(true, false, 0, 0));
        standing.put(scaffold, () -> restingOn(base));
        var secondary = mock(BlockDropsEvent.class);
        when(secondary.getPos()).thenReturn(base);
        doAnswer(call -> {
            walls.onDrops(secondary);
            standing.remove(base);
            return standing.remove(head) != null;
        }).when(level).destroyBlock(head, false);
        assertTrue(walls.removeWithoutDrops(left));
        assertTrue(standing.isEmpty());
        verify(secondary).setCanceled(true);
    }

    @Test
    void suspiciousSandIsNotASupportAfterTheBlockBelowItBreaks() {
        var bottom = placeSupport();
        var suspicious = bottom.above();
        var scaffold = bottom.above(2);
        standing.put(suspicious, () -> new WallBlocks.Support(true,
                WallBlocks.Loaded.falls(BrushableBlock.class, !standing.containsKey(bottom), null, true), 0, 0));
        standing.put(scaffold, () -> restingOn(suspicious));
        doAnswer(call -> {
            standing.remove(suspicious);
            return null;
        }).when(blocks).fall(suspicious);
        assertTrue(walls.removeWithoutDrops(left));
        assertTrue(standing.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(classes = {FallingBlock.class, BrushableBlock.class})
    void fallingSandAboveABreachDoesNotDropOnAHalfSlab(Class<? extends Block> firstLayer) {
        var bottom = placeSupport();
        var first = bottom.above();
        var sand = first.above();
        var slab = bottom.below();
        standing.put(slab, () -> new WallBlocks.Support(true, false, 0, 0));
        standing.put(first, () -> new WallBlocks.Support(true,
                WallBlocks.Loaded.falls(firstLayer, !standing.containsKey(bottom), null, true), 0, 0));
        standing.put(sand, () -> new WallBlocks.Support(true, !standing.containsKey(first), 0, 0));
        var dropFlags = new HashMap<BlockPos, Boolean>();
        doAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            walls.onFall(value -> dropFlags.put(pos, value));
            standing.remove(pos);
            return null;
        }).when(blocks).fall(any());
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(Set.of(slab), standing.keySet());
        assertEquals(Map.of(first, false, sand, false), dropFlags);
        walls.onFall(value -> fail("Normal falling blocks keep their drop flag"));
    }

    @Test
    void aStalactiteFallsAfterItsSupportIsBreached() {
        var support = placeSupport();
        var tip = support.below();
        standing.put(tip, () -> {
            boolean survives = standing.containsKey(support);
            return new WallBlocks.Support(survives,
                    WallBlocks.Loaded.falls(PointedDripstoneBlock.class, true, Direction.DOWN, survives), 0, 0);
        });
        var falling = new ArrayList<BlockPos>();
        doAnswer(call -> {
            falling.add(tip);
            standing.remove(tip);
            return null;
        }).when(blocks).fall(tip);
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(List.of(tip), falling);
    }

    @Test
    void aPlayersAlreadyUnstableScaffoldIsUnaffectedByAnUnrelatedBreach() {
        var target = placeSupport();
        var first = target.east();
        var second = first.east();
        var distance = new HashMap<>(Map.of(first, 0, second, 1));
        standing.put(first, () -> scaffold(distance.get(first), distance.getOrDefault(second, 7) + 1));
        standing.put(second, () -> scaffold(distance.get(second), distance.getOrDefault(first, 7) + 1));
        doAnswer(call -> {
            distance.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(blocks).setDistance(any(), anyInt());
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(Set.of(first, second), standing.keySet());
        assertEquals(Map.of(first, 0, second, 1), distance);
    }

    private WallBlocks.Support scaffold(int distance, int required) {
        return new WallBlocks.Support(required < 7, false, distance, Math.min(7, required));
    }

    @Test
    void aChorusBranchLosesItsDiagonalSupportWhenTheEndStoneIsBreached() {
        var endStone = placeSupport();
        var stem = endStone.above();
        var branch = stem.east();
        standing.put(stem, () -> restingOn(endStone));
        standing.put(branch, () -> new WallBlocks.Support(standing.containsKey(stem) && standing.containsKey(endStone),
                false, 0, 0));
        assertTrue(walls.removeWithoutDrops(left));
        assertTrue(standing.isEmpty());
    }

    @Test
    void failedRemovalDoesNotSuppressLaterDrops() {
        when(level.destroyBlock(SiegeData.pos(left), false)).thenThrow(new IllegalStateException());
        assertThrows(IllegalStateException.class, () -> walls.removeWithoutDrops(left));
        var ordinary = mock(BlockDropsEvent.class);
        walls.onDrops(ordinary);
        verify(ordinary, never()).setCanceled(true);
    }

    @Test
    void aPlayerWhoMovedBeyondTheVanillaBroadcastRadiusAlsoLosesTheCrack() {
        var client = new ArrayList<Integer>();
        var ally = new ArrayList<Integer>();
        var observers = new ArrayList<SiegeWalls.Viewer>();
        var local = new SiegeWalls(level, blocks, () -> observers);
        var nearby = new Vec3(-4, 70, 0);
        observers.add(new SiegeWalls.Viewer(nearby, packet -> client.add(packet.getProgress())));
        observers.add(new SiegeWalls.Viewer(nearby, packet -> ally.add(packet.getProgress())));
        var stone = Breach.Block.of("minecraft:stone", 1.5F);
        local.damaged(left, new Breach.Damage(stone, 15));
        observers.set(0, new SiegeWalls.Viewer(new Vec3(-4, 70, 80), packet -> client.add(packet.getProgress())));
        local.damaged(left, new Breach.Damage(stone, 10));
        local.clearDamage(left);
        assertEquals(List.of(5, -1), client);
        assertEquals(List.of(5, 6, -1), ally);
    }

    @Test
    void separateCracksSurviveRefreshUntilReplacementOrEndOfBattle() {
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD,
                true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        var data = new SiegeData(siege);
        var stone = Breach.Block.of("minecraft:stone", 1.5F);
        var ore = Breach.Block.of("minecraft:iron_ore", 3);
        siege.restoreBreach(left, new Breach.Damage(stone, 15));
        siege.restoreBreach(right, new Breach.Damage(ore, 5));
        record Crack(int id, BlockPos pos, int stage) {}
        var seen = new ArrayList<Crack>();
        when(level.isLoaded(any())).thenReturn(true);
        var observer = new SiegeWalls.Viewer(new Vec3(-4, 70, 0), packet ->
                seen.add(new Crack(packet.getId(), packet.getPos(), packet.getProgress())));
        when(blocks.material(SiegeData.pos(left))).thenReturn(stone);
        when(blocks.material(SiegeData.pos(right))).thenReturn(ore);
        var walls = new SiegeWalls(level, blocks, () -> List.of(observer));
        walls.refresh(data);
        assertEquals(2, seen.size());
        var a = seen.stream().filter(c -> c.pos.equals(SiegeData.pos(left))).findFirst().orElseThrow();
        var b = seen.stream().filter(c -> c.pos.equals(SiegeData.pos(right))).findFirst().orElseThrow();
        assertTrue(a.id < 0 && b.id < 0 && a.id != b.id);
        assertEquals(5, a.stage);
        assertEquals(9, b.stage);
        seen.clear();
        walls.changed(data, left);
        assertTrue(data.isDirty());
        assertEquals(30, siege.remaining(left, stone));
        walls.refresh(data);
        walls.clear();
        assertEquals(List.of(new Crack(a.id, a.pos, -1), b, new Crack(b.id, b.pos, -1)), seen);
    }
}
