package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillClickTest {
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
        assertFalse(AutoDrillBlock.refuel(siege, cell, InteractionHand.OFF_HAND, hand -> coal[hand.ordinal()],
                (hand, amount) -> coal[hand.ordinal()] -= amount));
        assertArrayEquals(new int[]{leftMain, leftOff}, coal);
        var amount = main + off - leftMain - leftOff;
        assertEquals((long) amount * AutoDrill.BLOCKS_PER_COAL,
                siege.drillAt(cell).orElseThrow().fuel());
    }
}
