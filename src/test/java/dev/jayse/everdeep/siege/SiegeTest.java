package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class SiegeTest {
    @Test
    void noSiegeBeforeTheCoreIsPlaced() {
        var siege = new Siege(ZOMBIES);
        var player = new Participant(new UUID(0, 1), Siege.Dimension.OVERWORLD, true, false,
                notice -> fail("Unexpected siege before placement"));
        assertFalse(siege.advance(36_000, List.of(player)));
        assertTrue(siege.view().isEmpty());
    }
}
