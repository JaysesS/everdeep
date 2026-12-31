package dev.jayse.everdeep.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class CoreDrillClickTest {
    @Test
    void holdingASpareCoreLetsTheInstalledDrillHandleTheClick() {
        var item = mock(CoreItem.class, CALLS_REAL_METHODS);
        var mine = mock(Level.class);
        var drill = new BlockPos(-8, 41, 12);
        var click = mock(UseOnContext.class);
        when(click.getLevel()).thenReturn(mine);
        when(click.getClickedPos()).thenReturn(drill);
        when(mine.isStateAtPosition(eq(drill), any())).thenReturn(true);
        assertEquals(InteractionResult.PASS, item.onItemUseFirst(null, click));
    }
}
