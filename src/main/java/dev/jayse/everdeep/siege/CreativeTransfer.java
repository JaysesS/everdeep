package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

// One ordered stream of inventory actions per connection, including rejected actions.
public final class CreativeTransfer {
    public enum Action { EDIT, DROP, PICK }
    public enum Result { APPLIED, LOCKED, STALE, CONFLICT, NO_SPACE, REPEATED }
    public record Change<T>(int slot, T before, T after) {}

    private long last;

    CreativeTransfer() {}

    public <T> Result apply(Artifacts.Inventory<T> inventory, long number, Action action, List<Change<T>> changes,
                            boolean locked, BiPredicate<T, T> same, BiConsumer<Integer, T> replace, Consumer<Change<T>> drop) {
        if (number <= last) return Result.REPEATED;
        last = number;
        if (locked) return Result.LOCKED;
        if (action == Action.DROP) {
            if (changes.size() != 1) return Result.STALE;
            var change = changes.getFirst();
            int remaining = inventory.count(change.after());
            if (remaining >= inventory.count(change.before())
                    || remaining > 0 && !inventory.sameItem(change.before(), change.after())) return Result.STALE;
        }
        var updates = new HashMap<Integer, T>();
        for (var change : changes) {
            int index = change.slot();
            if (index < 0 || index >= inventory.slots() || !same.test(inventory.item(index), change.before())
                    || updates.put(index, change.after()) != null) return Result.STALE;
        }
        if (action == Action.PICK) {
            for (var change : changes) {
                var old = change.before();
                if ((inventory.isBag(old) || inventory.artifact(old) != null || inventory.otherStorage(old))
                        && updates.values().stream().noneMatch(item -> same.test(old, item))) return Result.NO_SPACE;
            }
        }
        if (!Artifacts.accepts(inventory, updates, List.of())) return Result.CONFLICT;
        for (var change : changes) replace.accept(change.slot(), change.after());
        if (action == Action.DROP) drop.accept(changes.getFirst());
        return Result.APPLIED;
    }
}
