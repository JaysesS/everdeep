package dev.jayse.everdeep.client;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurretOverlayTest {
    @Test
    void shotsAreSeparateFromChatAndTheSiegeTimerAndDoNotSurviveLogout() {
        var shot = Component.translatable("everdeep.turret.shot", "A", 14.5, "1/64", 12);
        var empty = Component.translatable("everdeep.launcher.shot", "B", "0/64", 10);
        assertFalse(receive(shot, false));
        assertNull(TurretOverlay.line());
        for (var key : new String[]{"everdeep.weapon.miss", "everdeep.weapon.blocked"}) {
            var miss = Component.translatable(key, "0/64", 12);
            assertTrue(receive(miss, true));
            assertEquals(miss, TurretOverlay.line());
        }
        assertTrue(receive(shot, true));
        assertFalse(receive(Component.literal("50"), true));
        assertEquals(shot, TurretOverlay.line());
        TurretOverlay.tick(new ClientTickEvent.Post());
        assertTrue(receive(empty, true));
        for (int i = 0; i < 39; i++) TurretOverlay.tick(new ClientTickEvent.Post());
        assertEquals(empty, TurretOverlay.line());
        TurretOverlay.tick(new ClientTickEvent.Post());
        assertNull(TurretOverlay.line());
        assertTrue(receive(shot, true));
        TurretOverlay.disconnect(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
        assertNull(TurretOverlay.line());
    }

    private boolean receive(Component text, boolean overlay) {
        var message = new ClientChatReceivedEvent.System(text, overlay);
        TurretOverlay.receive(message);
        return message.isCanceled();
    }
}
