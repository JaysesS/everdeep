package dev.jayse.everdeep.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArtifactToolDurabilityTest {
    @Test
    void theWearerSeesTheRemainingPointsOnceEvenInAdvancedTooltips() {
        var lines = new ArrayList<Component>();
        ToolDurability.append(lines, 250, 6, false);
        assertEquals(List.of(Component.translatable("item.durability", 244, 250)), lines);
        ToolDurability.append(lines, 250, 6, true);
        assertEquals(1, lines.size());
        lines.clear();
        ToolDurability.append(lines, 250, 0, true);
        assertEquals(List.of(Component.translatable("item.durability", 250, 250)), lines);
    }
}
