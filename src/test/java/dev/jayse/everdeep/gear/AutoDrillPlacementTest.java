package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.InteractionResult;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillPlacementTest {
    @Test
    void twoClientsPredictOnlyTheClickAndOnlyOneServerStackIsConsumed() {
        var siege = new Siege(ZOMBIES);
        var cell = new Cell(-4, 12, 3);
        int[] held = {1, 1};
        var heard = new ArrayList<Integer>();
        for (boolean client : List.of(true, false)) {
            for (int i = 0; i < held.length; i++) {
                int player = i;
                Supplier<InteractionResult> install = () -> {
                    if (!siege.installDrill(MINING, cell, GearRarity.RARE, () -> true)) return InteractionResult.FAIL;
                    held[player]--;
                    return InteractionResult.CONSUME;
                };
                var result = AutoDrillItem.place(client, install, () -> heard.add(player));
                if (client) {
                    assertEquals(InteractionResult.SUCCESS, result);
                    assertArrayEquals(new int[]{1, 1}, held);
                    assertTrue(siege.installedDrills().isEmpty());
                    assertTrue(heard.isEmpty());
                } else {
                    assertEquals(player == 0 ? InteractionResult.CONSUME : InteractionResult.FAIL, result);
                }
            }
        }
        assertArrayEquals(new int[]{0, 1}, held);
        assertEquals(1, siege.installedDrills().size());
        assertEquals(List.of(0), heard);
    }
}
