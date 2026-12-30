package dev.jayse.everdeep.server;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StorageRemovalTest {
    @Test
    void detachingTheChestDoesNotSignalTheUnsupportedComparatorInTheNextChunk() {
        var chest = new BlockPos(16, 65, 0);
        var comparator = new BlockPos(15, 65, 0);
        var wire = new BlockPos(15, 65, 1);
        var remaining = new HashSet<>(Set.of(chest, comparator, wire));
        Level level = mock(Level.class);
        LevelChunk chunk = mock(LevelChunk.class);
        when(level.getBlockEntity(chest)).thenReturn(mock(BaseContainerBlockEntity.class));
        when(level.getChunkAt(chest)).thenReturn(chunk);
        doAnswer(call -> {
            remaining.remove(chest);
            return null;
        }).when(chunk).removeBlockEntity(chest);
        // NeoForge's Level independently notifies comparators after detaching from the chunk.
        doAnswer(call -> {
            chunk.removeBlockEntity(chest);
            remaining.remove(comparator);
            remaining.remove(wire);
            return null;
        }).when(level).removeBlockEntity(chest);

        new BaseConstruction.Demolition(level).discardStorage(SiegeData.cell(chest));
        assertEquals(Set.of(comparator, wire), remaining);
    }
}
