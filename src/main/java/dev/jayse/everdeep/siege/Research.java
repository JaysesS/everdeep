package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** A proposal and its votes belong to the world, independently of any one core. */
public record Research(long revision, Set<Technology> learned, Technology technology, int ticksLeft,
                       Map<UUID, Vote> votes) {
    static final Research NONE = new Research(0, Set.of(), null, 0, Map.of());

    public enum Technology {
        LONG_SHOT, FORTIFICATION, RESERVES, RETURN, STRONG_SHELL,
        GUIDANCE(LONG_SHOT), ARROW_FEED(FORTIFICATION, LONG_SHOT), SUPPLY(RESERVES),
        QUICK_RETURN(RETURN), FIELD_REPAIR(STRONG_SHELL, FORTIFICATION);

        private final List<Technology> requires;

        Technology(Technology... requires) {
            this.requires = List.of(requires);
        }

        public List<Technology> requires() { return requires; }
        public int price() { return requires.isEmpty() ? 1 : 2; }

        public boolean available(long points, Predicate<Technology> learned) {
            return points >= price() && !learned.test(this) && requires.stream().allMatch(learned);
        }
    }

    public enum Branch {
        MILITARY(Technology.GUIDANCE), ENGINEERING(Technology.ARROW_FEED), ECONOMY(Technology.SUPPLY),
        MAGIC(Technology.QUICK_RETURN), CORE(Technology.FIELD_REPAIR);

        private final Technology second;

        Branch(Technology second) { this.second = second; }

        public Technology first() { return second.requires().getFirst(); }
        public Technology second() { return second; }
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

    Research propose(Technology target, long points) {
        if (open() || target == null || !target.available(points, learned::contains)) return this;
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
        if (support <= eligible.size() / 2 || !technology.available(points, learned::contains)) return close();
        var studied = new HashSet<>(learned);
        studied.add(technology);
        return new Research(revision + 1, studied, technology, 0, Map.of());
    }

    Research close() {
        return new Research(revision + 1, learned, technology, 0, Map.of());
    }
}
