package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SiegeWallsTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final Cell left = new Cell(-4, 70, -5);
    private final Cell right = new Cell(-3, 70, -5);
    private final Level level = mock(Level.class);
    private final SiegeWalls walls = new SiegeWalls(level, List::of);

    @Test
    void removalSkipsOreAndSecondaryBlockLootButLeavesOrdinaryMiningAlone() {
        var pos = SiegeData.pos(left);
        var secondary = mock(BlockDropsEvent.class);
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

    @Test
    void unsupportedCactusDoesNotDropOnTheFollowingTick() {
        var bottom = SiegeData.pos(left);
        var standing = new HashSet<>(List.of(bottom, bottom.above(), bottom.above(2)));
        var dropped = new ArrayList<BlockPos>();
        when(level.destroyBlock(any(), anyBoolean())).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            if (!standing.remove(pos)) return false;
            if ((boolean) call.getArgument(1)) dropped.add(pos);
            return true;
        });
        var local = new SiegeWalls(level, List::of) {
            boolean unsupported(BlockPos pos) {
                return standing.contains(pos) && !standing.contains(pos.below());
            }
        };
        assertTrue(local.removeWithoutDrops(left));
        for (int i = 1; i <= 2; i++) {
            if (local.unsupported(bottom.above(i))) level.destroyBlock(bottom.above(i), true);
        }
        assertTrue(standing.isEmpty());
        assertEquals(List.of(), dropped);
    }

    @Test
    void aWeakenedScaffoldDoesNotCollectAnUnrelatedAlreadyUnsupportedBlock() {
        var support = SiegeData.pos(left);
        var scaffold = support.above();
        var end = scaffold.east();
        var unrelated = scaffold.west();
        var removed = new HashSet<BlockPos>();
        when(level.destroyBlock(any(), eq(false))).thenAnswer(call -> removed.add(call.getArgument(0)));
        var local = new SiegeWalls(level, List::of) {
            boolean weakened;

            boolean unsupported(BlockPos pos) {
                return !removed.contains(pos) && (pos.equals(unrelated) || pos.equals(end) && weakened);
            }

            List<BlockPos> weakenScaffolding(BlockPos pos) {
                if (!pos.equals(scaffold) || weakened) return List.of();
                var dependents = supportedNeighbors(pos);
                weakened = true;
                return dependents;
            }
        };
        assertTrue(local.removeWithoutDrops(left));
        assertEquals(Set.of(support, end), removed);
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
        var local = new SiegeWalls(level, () -> observers);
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
        var walls = new SiegeWalls(level, () -> List.of(observer)) {
            public Breach.Block block(Cell part) {
                return part.equals(left) ? stone : ore;
            }
        };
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
