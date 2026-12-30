package dev.jayse.everdeep.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArrivalPlatformTest {
    @Test
    void theFirstLandingUsesTheHighestSurfaceEvenWhenItsChunksWereNotLoaded() {
        var world = mock(Level.class);
        var border = mock(WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
        when(world.getMinBuildHeight()).thenReturn(-64);
        when(world.getMaxBuildHeight()).thenReturn(320);
        when(world.getHeight(eq(Heightmap.Types.WORLD_SURFACE), anyInt(), anyInt())).thenReturn(-64);
        var low = mock(LevelChunk.class);
        var hill = mock(LevelChunk.class);
        when(low.getHeight(eq(Heightmap.Types.WORLD_SURFACE), anyInt(), anyInt())).thenReturn(65);
        when(hill.getHeight(eq(Heightmap.Types.WORLD_SURFACE), anyInt(), anyInt())).thenReturn(80);
        when(hill.getHeight(Heightmap.Types.WORLD_SURFACE, 14, 14)).thenReturn(91);
        when(world.getChunkAt(any(BlockPos.class))).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            return pos.getX() < 0 && pos.getZ() < 0 ? hill : low;
        });
        assertEquals(new BlockPos(0, 92, 0), SafeTravel.platformFloor(world, BlockPos.ZERO, pos -> false));
        when(low.getHeight(Heightmap.Types.WORLD_SURFACE, 7, 0)).thenReturn(99);
        assertEquals(new BlockPos(0, 100, 0), SafeTravel.platformFloor(world, BlockPos.ZERO, pos -> false));
        when(low.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0)).thenReturn(101);
        when(hill.getHeight(Heightmap.Types.WORLD_SURFACE, 12, 15)).thenReturn(104);
        var gate = new BlockPos(0, 101, 0);
        assertEquals(gate.below(), SafeTravel.platformFloor(world, BlockPos.ZERO, gate::equals));
    }
}
