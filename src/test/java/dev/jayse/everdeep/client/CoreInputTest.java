package dev.jayse.everdeep.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoreInputTest {
    @Test
    void shiftClickAllowsTheOffhandBlockAfterAnEmptyMainHandPass() {
        var input = new CoreInput();
        assertTrue(input.allowBlockUse(false, true, true), "empty main hand passes");
        assertTrue(input.allowBlockUse(false, true, true), "offhand places its block");
        input.release();
        assertTrue(input.allowBlockUse(true, true, true), "both hands empty opens storage");
        assertFalse(input.allowBlockUse(true, true, true), "held use does not reopen");
        input.release();
        assertFalse(input.allowBlockUse(true, true, false), "sneak state has not reached the server yet");
    }
}
