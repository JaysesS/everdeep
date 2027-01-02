package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

public record PermanentRewards(Set<Reward> unlocked, List<Reward> options, int ticksLeft,
                               Map<UUID, Vote> votes, Reward result) {
    public enum Reward {
        POINTS, CROSSBOW_TURRET, DISCOUNT, STONE_LAUNCHER, PISTON_PUSHER,
        AUTO_DRILL, FEATHER, ARCHER_WARD, FIRE_WARD, WIND_RING, MINER_RING, PROSPECTOR_RING, MASTER_TALISMAN
    }

    public record Vote(Reward reward, int number) {}

    static final PermanentRewards NONE = new PermanentRewards(Set.of(), List.of(), 0, Map.of(), null);

    public PermanentRewards {
        unlocked = Set.copyOf(unlocked);
        options = List.copyOf(options);
        votes = Map.copyOf(votes);
    }

    public boolean open() {
        return ticksLeft > 0;
    }

    PermanentRewards offer(int cleared) {
        int width = cleared < 5 ? 2 : cleared < 10 ? 3 : 4;
        var offered = new ArrayList<Reward>();
        boolean hasWeapon = unlocked.contains(Reward.CROSSBOW_TURRET)
                || unlocked.contains(Reward.STONE_LAUNCHER) || unlocked.contains(Reward.PISTON_PUSHER);
        for (var reward : Reward.values()) {
            if (reward == Reward.AUTO_DRILL && !unlocked.contains(Reward.CROSSBOW_TURRET)) continue;
            if (reward == Reward.FEATHER && !hasWeapon) break;
            if (!unlocked.contains(reward)) offered.add(reward);
            if (offered.size() == width) break;
        }
        return new PermanentRewards(unlocked, offered, RewardVote.DURATION, Map.of(), null);
    }

    PermanentRewards unlock(Reward reward) {
        var next = new HashSet<>(unlocked);
        next.add(reward);
        return new PermanentRewards(next, options, ticksLeft, votes, result);
    }

    PermanentRewards vote(UUID player, int option, int number) {
        if (option < 0 || option >= options.size()) return this;
        var previous = votes.get(player);
        // A click in flight can lose eligibility. Only accepted clicks advance the server's sequence.
        if (number <= (previous == null ? 0 : previous.number())) return this;
        var updated = new HashMap<>(votes);
        updated.put(player, new Vote(options.get(option), number));
        return new PermanentRewards(unlocked, options, ticksLeft, updated, null);
    }

    PermanentRewards advance(int ticks, Set<UUID> eligible, IntUnaryOperator draw) {
        if (ticks < ticksLeft && !votes.keySet().containsAll(eligible)) {
            return new PermanentRewards(unlocked, options, ticksLeft - ticks, votes, null);
        }
        var winner = RewardVote.winner(options, eligible, id -> {
            var vote = votes.get(id);
            return vote == null ? null : vote.reward();
        }, draw);
        var closed = new PermanentRewards(unlocked, List.of(), 0, Map.of(), winner);
        return winner == Reward.POINTS ? closed : closed.unlock(winner);
    }
}
