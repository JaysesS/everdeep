package dev.jayse.everdeep.siege;

import java.util.function.IntUnaryOperator;

public final class TestWaves {
    public static final Wave.Planner ZOMBIES = onFlatGround(bound -> 0);

    public static Wave.Planner onFlatGround(IntUnaryOperator draw) {
        return new Wave.Planner(draw, column -> column, (x, z) -> true);
    }

    private TestWaves() {}
}
