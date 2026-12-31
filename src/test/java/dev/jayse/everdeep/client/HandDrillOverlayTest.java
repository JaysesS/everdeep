package dev.jayse.everdeep.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HandDrillOverlayTest {
    @Test
    void anotherPassAndTheSiegeTimerDoNotReplaceThePreviousResult() {
        var result = Component.translatable("everdeep.hand_drill.result", 9, 591);
        var next = Component.translatable("everdeep.hand_drill.start", 5);
        assertFalse(receive(result, false));
        assertTrue(lines().isEmpty());
        assertTrue(receive(result, true));
        tick(1);
        assertTrue(receive(next, true));
        assertFalse(receive(Component.literal("50"), true));
        var both = lines();
        assertEquals(2, both.size());
        assertTrue(both.containsValue(result));
        assertTrue(both.containsValue(next));
        tick(39);
        assertEquals(1, lines().size());
        assertTrue(lines().containsValue(next));
        tick(1);
        assertTrue(lines().isEmpty());
        assertTrue(receive(Component.translatable("everdeep.hand_drill.blocked"), true));
        assertTrue(receive(result, true));
        HandDrillOverlay.disconnect(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
        assertTrue(lines().isEmpty());
    }

    private boolean receive(Component text, boolean overlay) {
        var message = new ClientChatReceivedEvent.System(text, overlay);
        HandDrillOverlay.receive(message);
        return message.isCanceled();
    }

    private void tick(int count) {
        for (int i = 0; i < count; i++) HandDrillOverlay.tick(new ClientTickEvent.Post());
    }

    private Map<Integer, Component> lines() {
        var lines = new HashMap<Integer, Component>();
        HandDrillOverlay.draw((message, y) -> lines.put(y, message));
        return lines;
    }
}
