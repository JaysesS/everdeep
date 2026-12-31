package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.GolemSignal;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GolemAlertTest {
    @Test
    void theWarningWaitsForTheServerButTheImpactFadesByItself() {
        var signal = new GolemSignal(GolemSignal.State.WARNING, 850, 2, 31);
        var warning = List.of(Component.translatable("everdeep.golem.warning"),
                Component.translatable("everdeep.golem.status", 850.0, 2L, 31));
        assertEquals(warning, GolemAlert.lines(signal, 0));
        assertEquals(warning, GolemAlert.lines(signal, 30));
        assertTrue(GolemAlert.lines(GolemSignal.CLEAR, 0).isEmpty());
        assertEquals(List.of(Component.translatable("everdeep.golem.pulse")), GolemAlert.lines(GolemSignal.IMPACT, 19));
        assertTrue(GolemAlert.lines(GolemSignal.IMPACT, 20).isEmpty());
    }
}
