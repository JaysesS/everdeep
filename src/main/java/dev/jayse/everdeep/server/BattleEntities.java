package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity.RemovalReason;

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

    boolean joinSavedEnemy(T entity, long battle, UUID enemy, String dimension, CompoundTag persistent, SiegeData data) {
        // A logout checkpoint may contain deaths newer than the chunk on disk.
        boolean accepted = data.missing.accepts(battle, enemy, dimension, persistent)
                && (data.awaitingEnemies()
                        ? data.recountEnemy(battle, enemy, persistent.getInt(WaveAttack.WAVE))
                        : data.siege().tracksEnemy(battle, enemy));
        if (!accepted) {
            discard.accept(entity);
            return false;
        }
        return join(entity, battle, data.siege());
    }

    List<T> loaded() {
        return List.copyOf(battles.keySet());
    }

    boolean leaving(T entity, SiegeData data, long battle, UUID enemy, RemovalReason reason, Supplier<CompoundTag> snapshot) {
        // Rejecting an old chunk copy also calls discard before that copy has joined.
        if (battles.getOrDefault(entity, Siege.NO_BATTLE) != battle) return false;
        return data.missing.removed(data.siege(), battle, enemy, reason, snapshot);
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
