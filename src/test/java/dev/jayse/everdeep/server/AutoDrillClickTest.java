package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.AutoDrillItem;
import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AutoDrillClickTest {
    @Test
    void twoClientsPredictOnlyTheClickAndOnlyOneServerStackIsConsumed() {
        var item = mock(AutoDrillItem.class, CALLS_REAL_METHODS);
        doAnswer(call -> fail("Client entered vanilla placement before server approval")).when(item).getBlock();
        var mine = mock(Level.class);
        when(mine.isClientSide()).thenReturn(true);
        var siege = new Siege(ZOMBIES);
        var cell = new Cell(-4, 12, 3);
        int[] held = {1, 1};
        for (int i = 0; i < held.length; i++) {
            var click = mock(BlockPlaceContext.class);
            when(click.getLevel()).thenReturn(mine);
            assertEquals(InteractionResult.SUCCESS, item.place(click));
            verify(click, never()).getItemInHand();
        }
        for (int i = 0; i < held.length; i++) {
            int index = i;
            boolean ok = siege.installDrill(MINING, cell, GearRarity.RARE, () -> held[index]-- == 1);
            assertEquals(index == 0, ok);
        }
        assertArrayEquals(new int[]{0, 1}, held);
        assertEquals(1, siege.installedDrills().size());
    }

    @ParameterizedTest
    @CsvSource({"0,0,0,0", "0,5,0,0", "3,0,0,0", "3,5,0,5"})
    void oneClickUsesTheFirstStackOfCoalEvenWhenOnlyTheOffhandHasFuel(int main, int off,
                                                                     int leftMain, int leftOff) {
        var siege = new Siege(ZOMBIES);
        var cell = new Cell(-4, 12, 3);
        assertTrue(siege.installDrill(MINING, cell, GearRarity.RARE, () -> true));
        int[] coal = {main, off};
        boolean fueled = AutoDrillBlock.refuel(siege, cell, InteractionHand.MAIN_HAND, hand -> coal[hand.ordinal()],
                (hand, amount) -> coal[hand.ordinal()] -= amount);
        assertEquals(main + off > 0, fueled);
        assertArrayEquals(new int[]{leftMain, leftOff}, coal);
        var amount = main + off - leftMain - leftOff;
        assertEquals((long) amount * AutoDrill.BLOCKS_PER_COAL,
                siege.drillAt(cell).orElseThrow().fuel());
    }
}
