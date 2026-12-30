package dev.jayse.everdeep.siege;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

public record WaveRewards(Map<Bonus, Integer> earned, Bonus last, Map<UUID, Bonus> votes) {
    public enum Bonus { CORE, HEART, DAMAGE }

    public static final WaveRewards NONE = new WaveRewards(Map.of(), null, Map.of());

    public WaveRewards {
        earned = Map.copyOf(earned);
        votes = Map.copyOf(votes);
    }

    public List<Bonus> options() {
        return List.of(Bonus.CORE, Bonus.HEART, Bonus.DAMAGE);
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

    WaveRewards vote(UUID player, Bonus bonus) {
        var updated = new HashMap<>(votes);
        updated.put(player, bonus);
        return new WaveRewards(earned, last, updated);
    }

    WaveRewards resolve(Set<UUID> eligible, IntUnaryOperator draw) {
        var counts = new EnumMap<Bonus, Integer>(Bonus.class);
        options().forEach(option -> counts.put(option, 0));
        for (var id : eligible) {
            var vote = votes.get(id);
            if (vote != null) counts.merge(vote, 1, Integer::sum);
        }
        int max = java.util.Collections.max(counts.values());
        var leaders = options().stream().filter(option -> counts.get(option) == max).toList();
        var winner = leaders.get(leaders.size() == 1 ? 0 : draw.applyAsInt(leaders.size()));
        var updated = new EnumMap<Bonus, Integer>(Bonus.class);
        updated.putAll(earned);
        updated.merge(winner, 1, Integer::sum);
        return new WaveRewards(updated, winner, Map.of());
    }
}
