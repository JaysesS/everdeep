package dev.jayse.everdeep.siege;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public record HandDrill(GearRarity rarity, int damage) {
    public enum Axis {
        X, Y, Z;

        private Cell at(Cell center, int col, int row) {
            return switch (this) {
                case X -> center.offset(0, row, col);
                case Y -> center.offset(col, 0, row);
                case Z -> center.offset(col, row, 0);
            };
        }

        List<Cell> square(Cell center) {
            return List.of(center,
                    at(center, 0, -1), at(center, -1, 0), at(center, 1, 0), at(center, 0, 1),
                    at(center, -1, -1), at(center, 1, -1), at(center, -1, 1), at(center, 1, 1));
        }
    }
    public enum Level {
        IRON, DIAMOND;

        static Level forRarity(GearRarity rarity) {
            return switch (rarity) {
                case COMMON, UNCOMMON -> IRON;
                default -> DIAMOND;
            };
        }
    }

    public record Rock(String id, Level required, float hardness, boolean liquid, boolean hasBlockEntity, boolean placed) {
        boolean accessible(Level level) {
            return !liquid && !hasBlockEntity && !placed && hardness >= 0 && level.ordinal() >= required.ordinal();
        }
    }

    public interface World {
        Rock rock(Cell cell);
        float speed(Cell cell);
        boolean mine(Cell cell);
        int applyWear();
    }

    public int durability() {
        return switch (rarity) {
            case COMMON -> 600;
            case UNCOMMON -> 900;
            case RARE -> 1350;
            case EPIC -> 2000;
            case LEGENDARY -> 3000;
        };
    }

    public int remaining() { return durability() - damage; }

    public float speedMultiplier() { return 1f + rarity.ordinal() * .25f; }

    public Level level() {
        return Level.forRarity(rarity);
    }

    Optional<Pass> start(Cell center, Axis axis, World world, Predicate<Cell> allowed) {
        if (damage < 0 || damage >= durability()) return Optional.empty();
        var targets = new LinkedHashMap<Cell, Rock>();
        int ticks = 1;
        for (var cell : axis.square(center)) {
            if (!allowed.test(cell)) continue;
            var rock = world.rock(cell);
            if (rock == null || !rock.accessible(level())) continue;
            float speed = world.speed(cell);
            if (!(speed > 0)) continue;
            ticks = Math.max(ticks, ticksFor(rock.hardness(), speed));
            targets.put(cell, rock);
        }
        return targets.isEmpty() ? Optional.empty() : Optional.of(new Pass(ticks, targets, allowed));
    }

    private static int ticksFor(float hardness, float speed) {
        if (!Float.isFinite(speed)) return 1;
        if (!Float.isFinite(hardness)) return Integer.MAX_VALUE;
        // As with automatic drills, round up only after dividing the decimal inputs.
        var work = new BigDecimal(Float.toString(hardness)).multiply(BigDecimal.valueOf(30));
        var time = work.divide(new BigDecimal(Float.toString(speed)), 0, RoundingMode.CEILING);
        return time.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
    }

    public final class Pass {
        private final int ticks;
        private final Map<Cell, Rock> targets;
        private final Predicate<Cell> allowed;
        private int ticksLeft;
        private int mined;

        private Pass(int ticks, Map<Cell, Rock> targets, Predicate<Cell> allowed) {
            this.ticks = ticks;
            this.ticksLeft = ticks;
            this.targets = targets;
            this.allowed = allowed;
        }

        public int ticks() { return ticks; }
        public int mined() { return mined; }

        public boolean advance(int elapsed, World world) {
            if (ticksLeft == 0) return true;
            if (elapsed <= 0) return false;
            ticksLeft = Math.max(0, ticksLeft - elapsed);
            if (ticksLeft > 0) return false;
            int left = remaining();
            for (var entry : targets.entrySet()) {
                var cell = entry.getKey();
                if (!allowed.test(cell) || !entry.getValue().equals(world.rock(cell))) continue;
                if (!world.mine(cell)) continue;
                mined++;
                left -= world.applyWear();
                if (left <= 0) break;
            }
            return true;
        }
    }
}
