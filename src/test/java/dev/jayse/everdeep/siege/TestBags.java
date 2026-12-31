package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class TestBags {
    static final class Stack {
        final String item;
        final List<Stack> contents = new ArrayList<>();
        GearRarity rarity = GearRarity.COMMON;

        final int count;

        Stack(String item) { this(item, 1); }

        Stack(String item, int count) {
            this.item = item;
            this.count = count;
        }
    }

    static Bag bag(Stack item) {
        for (var kind : Bag.Kind.values()) {
            if (kind.path().equals(item.item)) return new Bag(kind, item.rarity);
        }
        return null;
    }

    static final GearRarity.Crafting<Stack> table = new GearRarity.Crafting<>() {
        public GearRarity rarity(Stack item) { return bag(item) == null ? null : item.rarity; }
        public String id(Stack item) { return item.item; }
        public Stack copy(Stack item) {
            var result = new Stack(item.item, item.count);
            result.rarity = item.rarity;
            result.contents.addAll(item.contents);
            return result;
        }
        public void setRarity(Stack item, GearRarity rarity) { item.rarity = rarity; }
    };

    static final Stack EMPTY = new Stack("air");

    static final class Player implements Bag.Owner<Stack>, Artifacts.Inventory<Stack> {
        final Map<Integer, Stack> inventory = new HashMap<>();
        Bag.Session<Stack> menu;
        List<Stack> slots;
        Runnable changed;

        public int slots() { return 42; }
        public boolean isBag(Stack stack) { return TestBags.bag(stack) != null; }
        public boolean canOpen(Stack stack) { return bag(stack) != null; }
        public int count(Stack stack) { return stack.count; }
        public Artifacts.Kind artifact(Stack stack) {
            for (var kind : Artifacts.Kind.values()) if (stack.item.equals(kind.path())) return kind;
            return null;
        }
        public GearRarity rarity(Stack stack) { return stack.rarity; }
        public Stack item(int slot) { return inventory.getOrDefault(slot, EMPTY); }
        public Bag bag(Stack item) {
            var bag = TestBags.bag(item);
            return bag != null && bag.canOpen(item.count, item.contents.size()) ? bag : null;
        }
        public List<Stack> contents(Stack item) { return List.copyOf(item.contents); }
        public void save(Stack item, List<Stack> contents) {
            item.contents.clear();
            item.contents.addAll(contents);
        }

        void open(int held) {
            bind(Siege.openBag(this, held).orElseThrow());
        }

        void bind(Bag.Session<Stack> session) {
            menu = session;
            slots = new ArrayList<>(Collections.nCopies(menu.open().bag().slots(), EMPTY));
            changed = null;
            menu.bind(slots, notify -> changed = notify);
        }

        void put(int slot, Stack stack) {
            put(slot, stack, Bag.Cargo.MINERAL);
        }

        void put(int slot, Stack stack, Bag.Cargo cargo) {
            assertTrue(menu.open().bag().accepts(cargo));
            slots.set(slot, stack);
            changed.run();
        }

        void check(Bag.Kind kind, GearRarity rarity, List<Stack> expected, int used) {
            var bag = menu.open().bag();
            assertTrue(menu.valid());
            assertEquals(kind, bag.kind());
            assertEquals(rarity, bag.rarity());
            assertEquals(expected, slots);
            assertEquals(used, bag.occupied(index -> slots.get(index) != EMPTY));
        }
    }
}
