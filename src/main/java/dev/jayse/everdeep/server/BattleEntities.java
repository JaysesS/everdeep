package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

final class BattleEntities<T> {
    // Hidden sections retain their entities, but a fully unloaded chunk must be free to release them.
    private final Map<T, Long> battles = new WeakHashMap<>();
    private final Consumer<T> discard;

    BattleEntities(Consumer<T> discard) {
        this.discard = discard;
    }

    boolean join(T entity, long id, Siege siege) {
        if (siege.expired(id)) {
            // NBT loading links passengers to their vehicle before the join event.
            discard.accept(entity);
            return false;
        }
        if (id != Siege.NO_BATTLE) battles.put(entity, id);
        return true;
    }

    List<T> loaded() {
        return List.copyOf(battles.keySet());
    }

    void removeExpired(Siege siege) {
        for (var entity : loaded()) {
            if (siege.expired(battles.get(entity))) {
                battles.remove(entity);
                discard.accept(entity);
            }
        }
    }
}
