package dev.jayse.everdeep.siege;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SiegeTest {
    @Test
    void noSiegeBeforeTheCoreIsPlaced() {
        var siege = new Siege();
        siege.advance(36_000, java.util.Set.of());
        assertTrue(siege.view().isEmpty());
    }
}
