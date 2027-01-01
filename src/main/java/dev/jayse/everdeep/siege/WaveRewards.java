package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

public record WaveRewards(Map<Bonus, Integer> earned, Bonus last, Map<UUID, Vote> votes, List<Bonus> options) {
    public enum Bonus { CORE, HEART, DAMAGE, WALL, DISCOUNT }
    public record Vote(Bonus bonus, int number) {}

    public static final WaveRewards NONE = new WaveRewards(Map.of(), null, Map.of());

    public WaveRewards {
        earned = Map.copyOf(earned);
        votes = Map.copyOf(votes);
        options = List.copyOf(options);
    }

    // Before format 22 all ballots had these three buttons in this order.
    public WaveRewards(Map<Bonus, Integer> earned, Bonus last, Map<UUID, Vote> votes) {
        this(earned, last, votes, List.of(Bonus.CORE, Bonus.HEART, Bonus.DAMAGE));
    }

    WaveRewards offer(boolean discount, IntUnaryOperator draw) {
        var pool = new ArrayList<>(List.of(Bonus.CORE, Bonus.HEART, Bonus.DAMAGE, Bonus.WALL));
        if (discount) pool.add(Bonus.DISCOUNT);
        var shown = new ArrayList<Bonus>();
        while (shown.size() < 3) shown.add(pool.remove(draw.applyAsInt(pool.size())));
        return new WaveRewards(earned, last, Map.of(), shown);
    }

    public int count(Bonus bonus) {
        return earned.getOrDefault(bonus, 0);
    }

    public int extraHealth() {
        return count(Bonus.HEART) * 2;
    }

    public record Health(double health, int extra) {}

    public Optional<Health> applyHearts(double health, double previousExtra, double equippedExtra, boolean alive) {
        if (!alive || equippedExtra == extraHealth()) return Optional.empty();
        return Optional.of(new Health(health + Math.max(0, extraHealth() - previousExtra), extraHealth()));
    }

    public double attackMultiplier() {
        return 1 + count(Bonus.DAMAGE) * 0.1;
    }

    public int voteNumber(UUID player) {
        var vote = votes.get(player);
        return vote == null ? 0 : vote.number();
    }

    WaveRewards vote(UUID player, Bonus bonus) {
        var updated = new HashMap<>(votes);
        updated.put(player, new Vote(bonus, voteNumber(player) + 1));
        return new WaveRewards(earned, last, updated, options);
    }

    boolean allVoted(Set<UUID> eligible) {
        return !eligible.isEmpty() && votes.keySet().containsAll(eligible);
    }

    WaveRewards resolve(Set<UUID> eligible, IntUnaryOperator draw) {
        var counts = new EnumMap<Bonus, Integer>(Bonus.class);
        options().forEach(option -> counts.put(option, 0));
        for (var id : eligible) {
            var vote = votes.get(id);
            if (vote != null) counts.merge(vote.bonus(), 1, Integer::sum);
        }
        int max = java.util.Collections.max(counts.values());
        var leaders = options().stream().filter(option -> counts.get(option) == max).toList();
        var winner = leaders.get(leaders.size() == 1 ? 0 : draw.applyAsInt(leaders.size()));
        var updated = new EnumMap<Bonus, Integer>(Bonus.class);
        updated.putAll(earned);
        updated.merge(winner, 1, Integer::sum);
        return new WaveRewards(updated, winner, Map.of(), options);
    }
}
