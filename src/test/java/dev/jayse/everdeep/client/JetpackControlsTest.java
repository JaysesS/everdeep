package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.JetpackPackets.Input;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Jetpack;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JetpackControlsTest {
    @Test
    void theClientSendsOnlyTheJumpStateWhileEquippedInTheAirAndOnceWhenItStops() {
        var controls = new JetpackControls();
        var messages = new ArrayList<Input>();
        var worn = new Jetpack(GearRarity.COMMON, 42);
        controls.update(worn, true, false, messages::add);
        controls.update(null, true, true, messages::add);
        controls.update(worn, false, true, messages::add);
        assertTrue(messages.isEmpty());
        controls.update(worn, true, true, messages::add);
        controls.update(worn, true, true, messages::add);
        controls.update(worn, false, true, messages::add);
        controls.update(worn, false, true, messages::add);
        assertEquals(List.of(new Input(true), new Input(true), new Input(false)), messages);
        assertEquals(38, worn.remaining());
    }

    @Test
    void removingOrEmptyingThePackStopsTheRequestEvenWithJumpHeld() {
        var controls = new JetpackControls();
        var messages = new ArrayList<Input>();
        var last = new Jetpack(GearRarity.COMMON, 79);
        controls.update(last, true, true, messages::add);
        controls.update(null, true, true, messages::add);
        controls.update(last, true, true, messages::add);
        controls.update(new Jetpack(GearRarity.COMMON, 80), true, true, messages::add);
        assertEquals(List.of(new Input(true), new Input(false), new Input(true), new Input(false)), messages);
    }
}
