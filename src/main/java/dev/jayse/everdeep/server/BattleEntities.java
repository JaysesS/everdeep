package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

final class BattleEntities<T> {
    // Hidden sections retain their entities, but a fully unloaded chunk must be free to release them.
    private final Map<T, Long> battles = new WeakHashMap<>();

    boolean join(T entity, long id, Siege siege) {
        if (siege.expired(id)) return false;
        if (id != Siege.NO_BATTLE) battles.put(entity, id);
        return true;
    }

    List<T> loaded() {
        return List.copyOf(battles.keySet());
    }

    void removeExpired(Siege siege, Consumer<T> discard) {
        for (var entity : loaded()) {
            if (siege.expired(battles.get(entity))) {
                battles.remove(entity);
                discard.accept(entity);
            }
        }
    }
}
