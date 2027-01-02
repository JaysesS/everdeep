package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;

public record PermanentRewards(Set<Reward> unlocked, List<Reward> options, int ticksLeft,
                               Map<UUID, Vote> votes, List<Reward> granted, int total) {
    public enum Reward {
        POINTS, CROSSBOW_TURRET, DISCOUNT, STONE_LAUNCHER, PISTON_PUSHER,
        AUTO_DRILL, FEATHER, ARCHER_WARD, FIRE_WARD, WIND_RING, MINER_RING, PROSPECTOR_RING, MASTER_TALISMAN
    }

    public record Vote(Reward reward, int number) {}

    public static final Map<String, Reward> RECIPES = Arrays.stream(Reward.values())
            .filter(reward -> reward != Reward.POINTS && reward != Reward.DISCOUNT)
            .collect(Collectors.toUnmodifiableMap(reward -> "everdeep:" + reward.name().toLowerCase(Locale.ROOT),
                    reward -> reward));

    static final PermanentRewards NONE = new PermanentRewards(Set.of(), List.of(), 0, Map.of(), List.of(), 0);

    public PermanentRewards {
        unlocked = Set.copyOf(unlocked);
        options = List.copyOf(options);
        votes = Map.copyOf(votes);
        granted = List.copyOf(granted);
    }

    public boolean open() {
        return ticksLeft > 0;
    }

    public int round() {
        return granted.size() + (open() ? 1 : 0);
    }

    public Reward result() {
        return granted.isEmpty() ? null : granted.getLast();
    }

    long extraPointsSince(int previous) {
        return granted.subList(previous, granted.size()).stream().filter(r -> r == Reward.POINTS).count() * 2;
    }

    PermanentRewards start(int cleared, int bosses) {
        return offer(cleared, List.of(), 1 + bosses);
    }

    private PermanentRewards offer(int cleared, List<Reward> given, int choices) {
        if (given.size() == choices) return new PermanentRewards(unlocked, List.of(), 0, Map.of(), given, choices);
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
        return new PermanentRewards(unlocked, offered, RewardVote.DURATION, Map.of(), given, choices).finishIfOnlyPoints();
    }

    PermanentRewards finishIfOnlyPoints() {
        if (!open() || !options.equals(List.of(Reward.POINTS))) return this;
        var all = new ArrayList<>(granted);
        while (all.size() < total) all.add(Reward.POINTS);
        return new PermanentRewards(unlocked, List.of(), 0, Map.of(), all, total);
    }

    PermanentRewards unlock(Reward reward) {
        var next = new HashSet<>(unlocked);
        next.add(reward);
        return new PermanentRewards(next, options, ticksLeft, votes, granted, total);
    }

    PermanentRewards vote(UUID player, int option, int number) {
        if (option < 0 || option >= options.size()) return this;
        var previous = votes.get(player);
        // A click in flight can lose eligibility. Only accepted clicks advance the server's sequence.
        if (number <= (previous == null ? 0 : previous.number())) return this;
        var updated = new HashMap<>(votes);
        updated.put(player, new Vote(options.get(option), number));
        return new PermanentRewards(unlocked, options, ticksLeft, updated, granted, total);
    }

    PermanentRewards advance(int ticks, Set<UUID> eligible, IntUnaryOperator draw, int cleared) {
        if (ticks < ticksLeft && !votes.keySet().containsAll(eligible)) {
            return new PermanentRewards(unlocked, options, ticksLeft - ticks, votes, granted, total);
        }
        var winner = RewardVote.winner(options, eligible, id -> {
            var vote = votes.get(id);
            return vote == null ? null : vote.reward();
        }, draw);
        var given = new ArrayList<>(granted);
        given.add(winner);
        var next = winner == Reward.POINTS ? this : unlock(winner);
        return next.offer(cleared, given, total);
    }
}
