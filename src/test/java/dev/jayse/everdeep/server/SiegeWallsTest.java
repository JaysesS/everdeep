package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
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
    private final SiegeWalls walls = new SiegeWalls(level, ignored -> fail());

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
        doAnswer(call -> {
            if (client.isEmpty()) client.add(call.getArgument(2));
            return null;
        }).when(level).destroyBlockProgress(anyInt(), any(), anyInt());
        var local = new SiegeWalls(level, packet -> client.add(packet.getProgress()));
        local.cracks(left, 5);
        local.cracks(left, -1);
        assertEquals(List.of(5, -1), client);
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
        doAnswer(call -> {
            seen.add(new Crack(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
            return null;
        }).when(level).destroyBlockProgress(anyInt(), any(), anyInt());
        when(level.isLoaded(any())).thenReturn(true);
        var walls = new SiegeWalls(level, packet ->
                seen.add(new Crack(packet.getId(), packet.getPos(), packet.getProgress()))) {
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
