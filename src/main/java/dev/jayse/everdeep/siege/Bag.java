package dev.jayse.everdeep.siege;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

public record Bag(Kind kind, GearRarity rarity) {
    public enum Kind {
        MINERS_BAG, BACKPACK;

        public String path() { return name().toLowerCase(Locale.ROOT); }
    }

    public enum Cargo {
        MINERAL, ARTIFACT, STORAGE, OTHER;

        public static Cargo of(String id, boolean portable, Predicate<String> tagged) {
            if (portable) return STORAGE;
            if (id.equals("minecraft:redstone")) return OTHER;
            if (tagged.test("everdeep:artifacts")) return ARTIFACT;
            if (id.equals("minecraft:coal") || tagged.test("c:raw_materials") || tagged.test("c:gems")) return MINERAL;
            return OTHER;
        }
    }

    public interface Pickup<T> {
        int count();
        int slots();
        Session<T> active();
        void pack(Session<T> bag);
        boolean addToInventory();
        void showRemainder();
    }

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

    public interface Owner<T> {
        T item(int slot);
        Bag bag(T item);
        List<T> contents(T item);
        void save(T item, List<T> slots);
    }

    public record Session<T>(Open open, Owner<T> owner, T source) {
        public boolean valid() {
            return owner.item(open.held()) == source && open.bag().equals(owner.bag(source));
        }

        public void bind(List<T> slots, Consumer<Runnable> onChange) {
            Collections.copy(slots, owner.contents(source));
            onChange.accept(() -> {
                if (valid()) owner.save(source, slots);
            });
        }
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
