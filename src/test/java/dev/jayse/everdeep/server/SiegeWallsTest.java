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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    private WallBlocks.Support ordinary(boolean survives) {
        return new WallBlocks.Support(Block.class, survives, false, null, 0, false);
    }

    private WallBlocks.Support restingOn(BlockPos pos) {
        return ordinary(standing.containsKey(pos));
    }

    private final Map<BlockPos, Integer> distances = new HashMap<>();

    private void scaffold(BlockPos pos, int distance) {
        distances.put(pos, distance);
        standing.put(pos, () -> new WallBlocks.Support(ScaffoldingBlock.class, distances.get(pos) < 7, false,
                null, distances.get(pos), standing.containsKey(pos.below()) && !distances.containsKey(pos.below())));
    }

    private BlockPos placeSupport() {
        var bottom = SiegeData.pos(left);
        standing.put(bottom, () -> ordinary(true));
        when(blocks.isScaffold(any())).thenAnswer(call -> distances.containsKey((BlockPos) call.getArgument(0)));
        when(blocks.support(any())).thenAnswer(call -> {
            var state = standing.get((BlockPos) call.getArgument(0));
            return state == null ? null : state.get();
        });
        when(level.destroyBlock(any(), eq(false))).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            distances.remove(pos);
            return standing.remove(pos) != null;
        });
        doAnswer(call -> {
            distances.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(blocks).setDistance(any(), anyInt());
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
        var unrelated = scaffold.north();
        standing.put(support.west(6), () -> ordinary(true));
        for (int i = 0; i <= 6; i++) scaffold(scaffold.west(i), Math.min(i, 6 - i));
        scaffold(end, 1);
        standing.put(unrelated, () -> ordinary(false));
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(6, distances.get(scaffold));
        assertTrue(standing.containsKey(scaffold));
        assertTrue(standing.containsKey(unrelated));
        assertFalse(standing.containsKey(end));
    }

    @Test
    void aPistonBaseRemovedWithItsHeadCanLeaveScaffoldingUnsupported() {
        var head = placeSupport();
        var base = head.above();
        var scaffold = base.above();
        standing.put(base, () -> ordinary(true));
        scaffold(scaffold, 0);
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
        standing.put(suspicious, () -> new WallBlocks.Support(BrushableBlock.class, true,
                !standing.containsKey(bottom), null, 0, false));
        scaffold(scaffold, 0);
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
        standing.put(slab, () -> ordinary(true));
        standing.put(first, () -> new WallBlocks.Support(firstLayer, true, !standing.containsKey(bottom), null, 0, false));
        placeSand(sand);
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
            return new WallBlocks.Support(PointedDripstoneBlock.class, survives, true, Direction.DOWN, 0, false);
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
        scaffold(first, 0);
        scaffold(second, 1);
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(Set.of(first, second), standing.keySet());
        assertEquals(Map.of(first, 0, second, 1), distances);
    }

    @ParameterizedTest
    @ValueSource(ints = {6, 7})
    void onlyThePreviouslySupportedPartOfTheBrokenRowIsRemoved(int storedDistance) {
        var target = placeSupport();
        standing.put(target.west(5).below(), () -> ordinary(true));
        for (int i = 0; i <= 6; i++) scaffold(target.west(5).east(i), i);
        scaffold(target.east(2), storedDistance);
        assertTrue(walls.removeWithoutDrops(left));
        assertFalse(standing.containsKey(target.east()));
        assertTrue(standing.containsKey(target.east(2)));
        assertEquals(storedDistance, distances.get(target.east(2)));
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0,1", "2,1"})
    void removingTheLastRealSupportBreaksTheWholeRowRegardlessOfStaleDistances(int firstDistance, int middleDistance) {
        var target = placeSupport();
        var last = target.above();
        var middle = last.west();
        var first = middle.west();
        scaffold(first, firstDistance);
        scaffold(middle, middleDistance);
        scaffold(last, 0);
        assertTrue(walls.removeWithoutDrops(left));
        assertTrue(standing.isEmpty());
    }

    @Test
    void aSecondTowerSupportsOnlyTheReachablePartOfAnElevatedWalkway() {
        var base = placeSupport();
        var other = base.east(8);
        standing.put(other, () -> ordinary(true));
        for (int height = 1; height <= 3; height++) {
            scaffold(base.above(height), 0);
            scaffold(other.above(height), 0);
        }
        for (int x = 1; x < 8; x++) scaffold(base.above(3).east(x), Math.min(x, 8 - x));
        assertTrue(walls.removeWithoutDrops(left));
        assertFalse(standing.containsKey(base.above(3).east()));
        assertTrue(standing.containsKey(base.above(3).east(2)));
        assertEquals(6, distances.get(base.above(3).east(2)));
        assertTrue(standing.containsKey(other.above(3)));
        assertEquals(0, distances.get(other.above(3)));
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 6})
    void aNewSupportInTheSameTickKeepsTheWholeTopOfTheWalkwayStable(int length) {
        var target = placeSupport();
        int rightEnd = length + 2;
        standing.put(target.east(rightEnd + 5), () -> ordinary(true));
        for (int i = 0; i <= length; i++) scaffold(target.above().east(i), i);
        for (int i = 0; i <= 5; i++) scaffold(target.above().east(rightEnd + i), 5 - i);
        var top = target.above(2).east(length);
        scaffold(top, length);
        scaffold(top.east(), 6);
        scaffold(top.east(2), 5);
        standing.put(target.east(rightEnd), () -> ordinary(true));
        assertTrue(walls.removeWithoutDrops(left));
        assertFalse(standing.containsKey(top.below()));
        assertTrue(standing.containsKey(top));
        assertEquals(2, distances.get(top));
        assertEquals(1, distances.get(top.east()), "the next vanilla tick uses the eastern neighbor");
        assertEquals(0, distances.get(top.east(2)));
        assertEquals(0, distances.get(top.east(2).below()));
    }

    @Test
    void aTrapdoorClosingDuringTheBreachRestoresSupportThroughAnUnstableScaffold() {
        var target = placeSupport();
        var top = target.above();
        var lower = target.east();
        scaffold(top, 0);
        scaffold(lower.above(), 0);
        scaffold(lower, 0);
        // A powered top trapdoor has just opened below the lower scaffold.
        // Losing the redstone block closes it before the scheduled scaffold tick.
        doAnswer(call -> {
            standing.remove(target);
            standing.put(lower.below(), () -> ordinary(true));
            return true;
        }).when(level).destroyBlock(target, false);
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(1, distances.get(top));
        assertEquals(0, distances.get(lower.above()));
        assertEquals(0, distances.get(lower));
    }

    @Test
    void aColumnOfFallingSandNeedsOnlyOneSurveyOfTheSameScaffolding() {
        var target = placeSupport();
        standing.put(target.east(), () -> ordinary(true));
        for (int i = 1; i <= 8; i++) {
            var sand = target.above(i);
            placeSand(sand);
            scaffold(sand.east(), 0);
        }
        removeFallingSand();
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(9, standing.size());
        assertEquals(0, distances.get(target.above(8).east()));
        verify(blocks, times(1)).isScaffold(target.above(8).east());
    }

    @Test
    void aBreakingScaffoldDoesNotCheckSideAttachmentsOutsideTheLoadedArea() {
        var target = placeSupport().east(12);
        standing.put(target, () -> ordinary(true));
        for (int i = 0; i <= 6; i++) scaffold(target.above().east(i), i);
        var torch = target.above().east(7);
        standing.put(torch, () -> fail("the wall torch is attached to x=16"));
        assertTrue(walls.removeWithoutDrops(new Cell(target.getX(), target.getY(), target.getZ())));
        assertTrue(distances.isEmpty());
        assertTrue(standing.containsKey(torch));
    }

    @Test
    void aTowerOfSandAndScaffoldsDoesNotCheckTheDiagonalTorchAtItsFarEnd() {
        var target = placeSupport();
        var base = target;
        for (int span = 0; span < 8; span++) {
            for (int i = 0; i <= 6; i++) scaffold(base.above().east(i), i);
            base = base.above(2).east(6);
            placeSand(base);
        }
        for (int i = 0; i <= 2; i++) scaffold(base.above().east(i), i);
        var torch = base.above(2).east(3);
        standing.put(torch, () -> fail("the diagonal torch is attached to x=48"));
        removeFallingSand();
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(Set.of(torch), standing.keySet());
        verify(blocks, times(8)).fall(any());
    }

    private void placeSand(BlockPos sand) {
        standing.put(sand, () -> new WallBlocks.Support(FallingBlock.class, true,
                !standing.containsKey(sand.below()), null, 0, false));
    }

    private void removeFallingSand() {
        doAnswer(call -> {
            standing.remove((BlockPos) call.getArgument(0));
            return null;
        }).when(blocks).fall(any());
    }

    @Test
    void followingAScaffoldDoesNotQueryAWallTorchMountInAnUnloadedChunk() {
        var target = placeSupport();
        var row = target.above();
        // The last loaded chunk ends at x=15. The torch there faces west.
        int length = 14 - row.getX();
        for (int i = 0; i <= length; i++) {
            standing.put(target.east(i), () -> ordinary(true));
            scaffold(row.east(i), 0);
        }
        var torch = row.east(length + 1);
        standing.put(torch, () -> fail("checking the torch support would load x=16"));
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(1, distances.get(row));
        assertTrue(standing.containsKey(torch));
    }

    @Test
    void breakingTheWholeLeftSpanDoesNotDropTheFirstBlockOfTheNewRightSpan() {
        var target = placeSupport();
        var row = target.above();
        standing.put(target.east(14), () -> ordinary(true));
        standing.put(target.east(), () -> ordinary(true));
        scaffold(row, 0);
        for (int i = 1; i <= 14; i++) scaffold(row.east(i), Math.min(i - 1, 14 - i));
        standing.remove(target.east());
        standing.put(target.east(13), () -> ordinary(true));
        assertTrue(walls.removeWithoutDrops(left));
        for (int i = 0; i <= 6; i++) assertFalse(standing.containsKey(row.east(i)));
        assertTrue(standing.containsKey(row.east(7)));
        for (int i = 7; i <= 13; i++) assertEquals(13 - i, distances.get(row.east(i)));
    }

    @Test
    void distanceUpdateDoesNotDropTheAdjoiningBranchWhenPlayersMoveASupport() {
        var target = placeSupport();
        var center = target.above().south(6);
        standing.put(center.south(5).below(), () -> ordinary(true));
        standing.put(center.north().west(5).below(), () -> ordinary(true));
        standing.put(center.east(8).below(), () -> ordinary(true));
        for (int i = 0; i <= 6; i++) scaffold(center.north(i), Math.min(5 + i, 6 - i));
        for (int i = 1; i <= 5; i++) {
            scaffold(center.south(i), 5 - i);
            scaffold(center.north().west(i), 5 - i);
        }
        for (int i = 1; i <= 8; i++) scaffold(center.east(i), Math.min(5 + i, 8 - i));
        standing.remove(center.south(5).below());
        standing.put(center.east(7).below(), () -> ordinary(true));
        assertTrue(walls.removeWithoutDrops(left));
        assertEquals(6, distances.get(center));
        assertEquals(6, distances.get(center.east()));
        assertEquals(5, distances.get(center.east(2)));
    }

    @Test
    void aChorusBranchLosesItsDiagonalSupportWhenTheEndStoneIsBreached() {
        var endStone = placeSupport();
        var stem = endStone.above();
        var branch = stem.east();
        standing.put(stem, () -> restingOn(endStone));
        standing.put(branch, () -> ordinary(standing.containsKey(stem) && standing.containsKey(endStone)));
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
    void defendersExactlyInRangeOfEitherHalfReceiveBothDoorMarks() {
        var base = SiegeData.pos(left);
        var top = base.above();
        when(blocks.upperDoor(top)).thenReturn(true);
        var bottomEdge = new ArrayList<BlockPos>();
        var topEdge = new ArrayList<BlockPos>();
        var outside = new ArrayList<BlockPos>();
        var local = new SiegeWalls(level, blocks, () -> List.of(
                new SiegeWalls.Viewer(new Vec3(28, 70, -5), p -> bottomEdge.add(p.getPos())),
                new SiegeWalls.Viewer(new Vec3(28, 71, -5), p -> topEdge.add(p.getPos())),
                new SiegeWalls.Viewer(new Vec3(28.1, 70, -5), p -> outside.add(p.getPos()))));
        local.damaged(left, new Breach.Damage(new Breach.Block("minecraft:oak_door", 60), 30));
        assertEquals(List.of(base, top), bottomEdge);
        assertEquals(bottomEdge, topEdge);
        assertTrue(outside.isEmpty());
    }

    @Test
    void aDoorSharesDamageOnBothHalvesThroughReloadAndClearsBothCracksWhenReplaced() {
        var base = SiegeData.pos(left);
        var top = base.above();
        var upper = SiegeData.cell(top);
        var door = new Breach.Block("minecraft:oak_door", 60);
        when(blocks.upperDoor(top)).thenReturn(true);
        when(blocks.material(top)).thenReturn(door);
        when(blocks.material(base)).thenReturn(door);
        when(level.isLoaded(any())).thenReturn(true);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        var first = new Breach.Blow(new UUID(2, 1), left);
        var second = new Breach.Blow(new UUID(2, 2), upper);
        assertTrue(siege.breach(20, List.of(first, second), walls));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var data = SiegeData.load(saved, ZOMBIES, 20);
        assertEquals(Set.of(left), data.siege().breaches().keySet());
        assertEquals(50, data.siege().remaining(left, door));
        assertEquals(Set.of(first.enemy(), second.enemy()), data.siege().breaches().get(left).attackers());
        var marks = new HashMap<BlockPos, Integer>();
        var local = new SiegeWalls(level, blocks, () -> List.of(new SiegeWalls.Viewer(new Vec3(-4, 70, 0),
                packet -> marks.put(packet.getPos(), packet.getProgress()))));
        local.refresh(data);
        assertEquals(Map.of(base, 1, top, 1), marks);
        when(blocks.upperDoor(top)).thenReturn(false);
        local.changed(data, upper);
        assertEquals(Map.of(base, -1, top, -1), marks);
        assertEquals(60, data.siege().remaining(left, door));
    }

    @ParameterizedTest
    @CsvSource({"20,50,15", "40,30,1"})
    void loadingADoorWithSeparateOldHitsCombinesOnlyItsLatestAttackers(long lowTick, int topLeft, int expected) {
        var top = SiegeData.pos(left).above();
        var upper = SiegeData.cell(top);
        var door = new Breach.Block("minecraft:oak_door", 60);
        when(blocks.upperDoor(top)).thenReturn(true);
        when(blocks.material(top)).thenReturn(door);
        when(blocks.material(SiegeData.pos(left))).thenReturn(door);
        when(level.isLoaded(any())).thenReturn(true);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        siege.restoreBreach(left, new Breach.Damage(door, 25, lowTick, Set.of(new UUID(2, 1))));
        siege.restoreBreach(upper, new Breach.Damage(door, topLeft, 40, Set.of(new UUID(2, 2))));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var data = SiegeData.load(saved, ZOMBIES, 40);
        walls.refresh(data);
        walls.refresh(data);
        var attackers = lowTick == 40 ? Set.of(new UUID(2, 1), new UUID(2, 2)) : Set.of(new UUID(2, 2));
        assertEquals(Map.of(left, new Breach.Damage(door, expected, 40, attackers)), data.siege().breaches());
        verify(level, never()).destroyBlock(any(), anyBoolean());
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
