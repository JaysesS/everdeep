package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MiningRings {
    private static final int STEPS = 5;
    private static final int TIMEOUT = 100;
    private final Map<UUID, Series> active = new HashMap<>();

    private static final class Series {
        final GearRarity rarity;
        int steps;
        int remaining;

        Series(GearRarity rarity) { this.rarity = rarity; }
    }

    public record Bonus(int percent) {
        public float speed(float base) {
            if (percent == 0 || !Float.isFinite(base)) return base;
            // Preserve the game's decimal speed, including the airborne penalty.
            return new BigDecimal(Float.toString(base)).multiply(BigDecimal.valueOf(100L + percent, 2)).floatValue();
        }
    }

    private Series checkWornRing(UUID player, GearRarity rarity) {
        var series = active.get(player);
        if (series != null && series.rarity != rarity) {
            remove(player);
            return null;
        }
        return series;
    }

    void mined(UUID player, Artifacts worn, int blocks) {
        var rarity = worn.rarity(Artifacts.Kind.PROSPECTOR_RING);
        var series = checkWornRing(player, rarity);
        if (rarity == null || blocks <= 0) return;
        if (series == null) {
            series = new Series(rarity);
            active.put(player, series);
        }
        series.steps = Math.min(STEPS, series.steps + 1);
        series.remaining = TIMEOUT;
    }

    Bonus bonus(UUID player, Artifacts worn) {
        var series = checkWornRing(player, worn.rarity(Artifacts.Kind.PROSPECTOR_RING));
        int gained = series == null ? 0 : series.steps * worn.bonus(Artifacts.Kind.PROSPECTOR_RING) / STEPS;
        return new Bonus(worn.bonus(Artifacts.Kind.MINER_RING) + gained);
    }

    void advance(int ticks) {
        if (ticks > 0) active.values().removeIf(series -> (series.remaining -= ticks) <= 0);
    }

    void remove(UUID player) { active.remove(player); }
}
