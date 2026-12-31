package dev.jayse.everdeep.siege;

import java.util.Locale;
import java.util.function.IntPredicate;

public record Bag(Kind kind, GearRarity rarity) {
    public enum Kind {
        MINERS_BAG, BACKPACK;

        public String path() { return name().toLowerCase(Locale.ROOT); }
    }

    public enum Cargo { MINERAL, ARTIFACT, STORAGE, OTHER }

    public int slots() {
        return 9 * (rarity.ordinal() + (kind == Kind.MINERS_BAG ? 1 : 2));
    }

    public int occupied(IntPredicate hasItem) {
        int used = 0;
        for (int slot = 0; slot < slots(); slot++) {
            if (hasItem.test(slot)) used++;
        }
        return used;
    }

    public Open open(int held) {
        return new Open(this, held);
    }

    public record Open(Bag bag, int held) {
        public boolean canMove(int slot) { return slot != held; }
        public boolean canSwap(int slot, int other) { return canMove(slot) && canMove(other); }
    }

    public boolean accepts(Cargo cargo) {
        return switch (cargo) {
            case STORAGE -> false;
            case MINERAL, ARTIFACT -> true;
            case OTHER -> kind == Kind.BACKPACK;
        };
    }

    public interface Crafting<T> {
        Bag bag(T stack);
        String id(T stack);
        T copy(T stack);
        void setRarity(T stack, GearRarity rarity);
    }
}
