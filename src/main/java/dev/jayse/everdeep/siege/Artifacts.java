package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

public final class Artifacts {
    public enum Kind {
        FEATHER, FIRE_WARD, ARCHER_WARD, WIND_RING, MINER_RING, PROSPECTOR_RING, MASTER_TALISMAN;

        public String path() { return name().toLowerCase(Locale.ROOT); }

        public int bonus(GearRarity rarity) {
            return switch (this) {
                case FEATHER -> 20 * (rarity.ordinal() + 1);
                case MINER_RING -> 10 * (rarity.ordinal() + 1);
                case PROSPECTOR_RING -> 15 * (rarity.ordinal() + 1);
                case MASTER_TALISMAN -> switch (rarity) {
                    case COMMON -> 10;
                    case UNCOMMON -> 20;
                    case RARE -> 30;
                    case EPIC -> 45;
                    case LEGENDARY -> 60;
                };
                case WIND_RING -> switch (rarity) {
                    case COMMON -> 8;
                    case UNCOMMON -> 12;
                    case RARE -> 18;
                    case EPIC -> 25;
                    case LEGENDARY -> 35;
                };
                case FIRE_WARD, ARCHER_WARD -> switch (rarity) {
                    case COMMON -> 15;
                    case UNCOMMON -> 25;
                    case RARE -> 40;
                    case EPIC -> 55;
                    case LEGENDARY -> 75;
                };
            };
        }
    }

    public enum Harm {
        FALL(Kind.FEATHER), ARROW(Kind.ARCHER_WARD), FIRE(Kind.FIRE_WARD), LAVA(Kind.FIRE_WARD), OTHER(null);

        private final Kind protection;

        Harm(Kind protection) { this.protection = protection; }
    }

    public interface Inventory<T> {
        int slots();
        T item(int slot);
        boolean isBag(T stack);
        default boolean otherStorage(T stack) { return false; }
        default boolean canOpen(T stack) { return count(stack) == 1; }
        default boolean canPack(T bag, T item) { return !isBag(item) && !otherStorage(item); }
        Iterable<T> contents(T stack);
        default Iterable<T> accessibleContents(T bag) { return contents(bag); }
        int count(T stack);
        default boolean sameItem(T left, T right) { return left.equals(right); }
        Kind artifact(T stack);
        GearRarity rarity(T stack);
    }

    public enum Return { MOVED, NO_SPACE, CONFLICT }

    public record Space<T>(List<T> held, int empty, ToIntFunction<T> capacity) {
        boolean fits(Inventory<T> inventory, List<T> inputs) {
            int free = empty;
            var stacks = new ArrayList<>(held);
            int[] room = new int[held.size() + inputs.size()];
            for (int i = 0; i < held.size(); i++) {
                var item = held.get(i);
                room[i] = capacity.applyAsInt(item) - inventory.count(item);
            }
            for (var item : inputs) {
                int need = inventory.count(item);
                for (int i = 0; i < stacks.size() && need > 0; i++) {
                    if (room[i] <= 0 || !inventory.sameItem(item, stacks.get(i))) continue;
                    int merged = Math.min(need, room[i]);
                    need -= merged;
                    room[i] -= merged;
                }
                if (need == 0) continue;
                if (free-- <= 0 || need > capacity.applyAsInt(item)) return false;
                room[stacks.size()] = capacity.applyAsInt(item) - need;
                stacks.add(item);
            }
            return true;
        }
    }

    private final EnumMap<Kind, GearRarity> worn = new EnumMap<>(Kind.class);

    static <T> Artifacts carried(Inventory<T> player) {
        var result = new Artifacts();
        for (int i = 0; i < player.slots(); i++) {
            var stack = player.item(i);
            result.add(player, stack);
            if (player.isBag(stack) && player.canOpen(stack)) {
                for (var item : player.accessibleContents(stack)) result.add(player, item);
            }
        }
        return result;
    }

    static <T> boolean accepts(Inventory<T> player, T incoming, int replacedSlot) {
        var after = new Artifacts();
        if (hiddenCargo(player, incoming) || !after.include(player, incoming)) return false;
        if (after.worn.isEmpty()) return true;
        for (int i = 0; i < player.slots(); i++) {
            if (i != replacedSlot && !after.include(player, player.item(i))) return false;
        }
        return true;
    }

    static <T> boolean accepts(Inventory<T> player, Map<Integer, T> replacements, Iterable<T> returns) {
        var after = new Artifacts();
        for (var item : returns) if (hiddenCargo(player, item) || !after.include(player, item)) return false;
        for (var item : replacements.values()) if (hiddenCargo(player, item)) return false;
        for (int i = 0; i < player.slots(); i++) {
            if (!after.include(player, replacements.getOrDefault(i, player.item(i)))) return false;
        }
        return true;
    }

    // Creative pick-block can copy container contents without asking the item if it fits.
    private static <T> boolean hiddenCargo(Inventory<T> player, T stack) {
        if (player.isBag(stack)) {
            if (!player.canOpen(stack) || player.otherStorage(stack)) return true;
            for (var item : player.contents(stack)) if (!player.canPack(stack, item)) return true;
            return false;
        }
        if (!player.otherStorage(stack)) return false;
        for (var item : player.contents(stack)) {
            if (player.isBag(item) || player.artifact(item) != null || hiddenCargo(player, item)) return true;
        }
        return false;
    }

    // Admission counts ownership, including inaccessible contents restored from a save.
    private <T> boolean include(Inventory<T> player, T stack) {
        if (!add(player, stack)) return false;
        if (player.isBag(stack) || player.otherStorage(stack)) {
            for (var item : player.contents(stack)) if (!include(player, item)) return false;
        }
        return true;
    }

    private <T> boolean add(Inventory<T> player, T item) {
        var kind = player.artifact(item);
        return kind == null || worn.putIfAbsent(kind, player.rarity(item)) == null && player.count(item) == 1;
    }

    GearRarity rarity(Kind kind) { return worn.get(kind); }

    public boolean protectsTools() { return worn.containsKey(Kind.MASTER_TALISMAN); }

    public int toolWear(int units, IntUnaryOperator draw) {
        int chance = bonus(Kind.MASTER_TALISMAN);
        if (units <= 0 || chance == 0) return units;
        int spent = 0;
        for (int i = 0; i < units; i++) {
            if (draw.applyAsInt(100) >= chance) spent++;
        }
        return spent;
    }

    public boolean hasMiningRing() {
        return worn.containsKey(Kind.MINER_RING) || worn.containsKey(Kind.PROSPECTOR_RING);
    }

    int bonus(Kind kind) {
        var rarity = worn.get(kind);
        return rarity == null ? 0 : kind.bonus(rarity);
    }

    public int windPercent(boolean onFoot, boolean jetpackThrust) {
        return onFoot && !jetpackThrust ? bonus(Kind.WIND_RING) : 0;
    }

    public float damage(Harm source, float amount) {
        if (source == Harm.OTHER) return amount;
        var rarity = worn.get(source.protection);
        if (rarity == null) return amount;
        return amount * ((100 - source.protection.bonus(rarity)) / 100f);
    }
}
