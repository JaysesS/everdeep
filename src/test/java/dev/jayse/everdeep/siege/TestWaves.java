package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertTrue;

public final class TestWaves {
    public static final Wave.Planner ZOMBIES = onFlatGround(bound -> 0);

    public static Wave.Planner onFlatGround(IntUnaryOperator draw) {
        return dryGround(draw, column -> column, (x, z) -> true);
    }

    public static Wave.Planner dryGround(IntUnaryOperator draw, Function<Cell, Cell> surface,
                                         BiPredicate<Integer, Integer> loaded) {
        return new Wave.Planner(draw, surface, loaded, column -> null, bound -> bound - 1, bound -> 0);
    }

    public static void finishRewards(Siege siege, List<Participant> present) {
        int pending = siege.permanent().total() - siege.permanent().granted().size();
        for (int i = 0; i < pending; i++) siege.advancePermanent(60 * 20, present, bound -> bound - 1);
    }

    public static void study(Siege siege, List<Participant> team, Research.Technology technology) {
        assertTrue(siege.propose(siege.research().revision(), team.getFirst().id(), technology, team));
        long ballot = siege.research().revision();
        for (var player : team) assertTrue(siege.voteResearch(ballot, player.id(), true, 1, team));
        assertTrue(siege.research().learned().contains(technology));
    }

    private TestWaves() {}
}
