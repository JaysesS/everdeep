package dev.jayse.everdeep.siege;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public final class Artifacts {
    public enum Kind {
        FEATHER;

        public String path() { return name().toLowerCase(Locale.ROOT); }

        public int bonus(GearRarity rarity) {
            return 20 * (rarity.ordinal() + 1);
        }
    }

    public enum Harm { FALL, OTHER }

    public interface Inventory<T> {
        int slots();
        T item(int slot);
        boolean isBag(T stack);
        Iterable<T> contents(T stack);
        int count(T stack);
        Kind artifact(T stack);
        GearRarity rarity(T stack);
    }

    private final EnumMap<Kind, GearRarity> worn = new EnumMap<>(Kind.class);

    static <T> Artifacts carried(Inventory<T> player) {
        var result = new Artifacts();
        for (int i = 0; i < player.slots(); i++) result.include(player, player.item(i));
        return result;
    }

    static <T> boolean accepts(Inventory<T> player, T incoming, int replacedSlot) {
        var after = new Artifacts();
        if (!after.include(player, incoming)) return false;
        if (after.worn.isEmpty()) return true;
        for (int i = 0; i < player.slots(); i++) {
            if (i != replacedSlot && !after.include(player, player.item(i))) return false;
        }
        return true;
    }

    static <T> boolean accepts(Inventory<T> player, Map<Integer, T> replacements, Iterable<T> returns) {
        var after = new Artifacts();
        for (var item : returns) if (!after.include(player, item)) return false;
        for (int i = 0; i < player.slots(); i++) {
            if (!after.include(player, replacements.getOrDefault(i, player.item(i)))) return false;
        }
        return true;
    }

    private <T> boolean include(Inventory<T> player, T stack) {
        if (!player.isBag(stack)) return add(player, stack);
        boolean valid = player.count(stack) == 1;
        for (var item : player.contents(stack)) valid &= add(player, item);
        return valid;
    }

    private <T> boolean add(Inventory<T> player, T item) {
        var kind = player.artifact(item);
        return kind == null || worn.putIfAbsent(kind, player.rarity(item)) == null && player.count(item) == 1;
    }

    public float damage(Harm source, float amount) {
        if (source != Harm.FALL) return amount;
        var rarity = worn.get(Kind.FEATHER);
        if (rarity == null) return amount;
        return amount * ((100 - Kind.FEATHER.bonus(rarity)) / 100f);
    }
}
