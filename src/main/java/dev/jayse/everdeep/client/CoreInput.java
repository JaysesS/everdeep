package dev.jayse.everdeep.client;

public final class CoreInput {
    private boolean held;

    public boolean allowUse(boolean shiftKeyDown, boolean sneaking) {
        if (held) return false;
        held = true;
        // Vanilla sends the block interaction before the change in sneak state.
        return shiftKeyDown == sneaking;
    }

    public void release() {
        held = false;
    }
}
