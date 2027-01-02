package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

final class RewardVote {
    static final int DURATION = 60 * 20;

    static <T> T winner(List<T> options, Set<UUID> eligible, Function<UUID, T> choice, IntUnaryOperator draw) {
        var counts = new HashMap<T, Integer>();
        options.forEach(option -> counts.put(option, 0));
        for (var id : eligible) {
            var vote = choice.apply(id);
            if (vote != null) counts.merge(vote, 1, Integer::sum);
        }
        int max = java.util.Collections.max(counts.values());
        var leaders = options.stream().filter(option -> counts.get(option) == max).toList();
        return leaders.get(leaders.size() == 1 ? 0 : draw.applyAsInt(leaders.size()));
    }
}
