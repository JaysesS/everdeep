package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A proposal and its votes belong to the world, independently of any one core. */
public record Research(long revision, Set<Technology> learned, Technology technology, int ticksLeft,
                       Map<UUID, Vote> votes) {
    static final Research NONE = new Research(0, Set.of(), null, 0, Map.of());

    public enum Technology {
        LONG_SHOT, FORTIFICATION, RESERVES, RETURN, STRONG_SHELL;

        public int price() { return 1; }
    }

    public enum Access { ALLOWED, SPECTATOR, PAUSED, WRONG_PHASE }

    public record Vote(boolean support, int number) {}

    public Research {
        learned = Set.copyOf(learned);
        votes = Map.copyOf(votes);
    }

    public boolean open() {
        return ticksLeft > 0;
    }

    private boolean available(Technology target, long points) {
        return target != null && !learned.contains(target) && points >= target.price();
    }

    Research propose(Technology target, long points) {
        if (open() || !available(target, points)) return this;
        return new Research(revision + 1, learned, target, RewardVote.DURATION, Map.of());
    }

    Research vote(UUID player, boolean support, int number) {
        var previous = votes.get(player);
        if (!open() || number <= 0 || previous != null && number <= previous.number()) return this;
        var updated = new HashMap<>(votes);
        updated.put(player, new Vote(support, number));
        return new Research(revision, learned, technology, ticksLeft, updated);
    }

    Research advance(int ticks, Set<UUID> eligible, long points) {
        if (!open() || eligible.isEmpty()) return this;
        if (ticks < ticksLeft && !votes.keySet().containsAll(eligible)) {
            return ticks == 0 ? this : new Research(revision, learned, technology, ticksLeft - ticks, votes);
        }
        long support = eligible.stream().map(votes::get).filter(v -> v != null && v.support()).count();
        if (support <= eligible.size() / 2 || !available(technology, points)) return close();
        var studied = new HashSet<>(learned);
        studied.add(technology);
        return new Research(revision + 1, studied, technology, 0, Map.of());
    }

    Research close() {
        return new Research(revision + 1, learned, technology, 0, Map.of());
    }
}
