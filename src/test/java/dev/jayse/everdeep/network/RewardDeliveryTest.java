package dev.jayse.everdeep.network;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RewardDeliveryTest {
    @Test
    void aChoiceWaitsForCreditsAndContainersToClose() {
        var options = List.of("HEART", "CORE", "DAMAGE");
        assertFalse(new Choice(1, 60, options, -1, true).shouldShow(false, false));
        assertTrue(new Choice(1, 59, options, -1, false).shouldShow(true, false));
    }

    @Test
    void aPortalMayInterruptTheVoteButTheNextUpdateCanRestoreIt() {
        var update = new Choice(1, 32, List.of("CORE", "HEART", "DAMAGE"), 1, false);
        assertTrue(update.shouldShow(true, false));
        assertFalse(update.shouldShow(true, true));
        assertFalse(new Choice(1, 0, List.of(), -1, false).shouldShow(true, false));
    }
}
