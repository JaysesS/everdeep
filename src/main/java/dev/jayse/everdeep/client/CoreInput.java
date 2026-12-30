package dev.jayse.everdeep.client;

public final class CoreInput {
    private boolean held;

    public boolean allowUse(boolean shiftKeyDown, boolean sneaking) {
        if (held) return false;
        held = true;
        // Vanilla sends the block interaction before the change in sneak state.
        return shiftKeyDown == sneaking;
    }

    public boolean allowBlockUse(boolean handsEmpty, boolean shiftKeyDown, boolean sneaking) {
        return !handsEmpty || allowUse(shiftKeyDown, sneaking);
    }

    public void release() {
        held = false;
    }
}
