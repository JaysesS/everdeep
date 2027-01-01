package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity.RemovalReason;

final class MissingEnemies {
    static final String REVISION = "everdeep_recovery";

    interface World {
        boolean present(UUID id);
        boolean ready(String dimension, int chunkX, int chunkZ);
        boolean restore(UUID id, CompoundTag state);
    }

    private record Snapshot(long battle, CompoundTag state, boolean removed) {
        boolean matches(String dimension, CompoundTag persistent) {
            var saved = state.getCompound("NeoForgeData");
            return !removed && dimension.equals(state.getString("Dimension"))
                    && saved.hasUUID(REVISION) && saved.get(REVISION).equals(persistent.get(REVISION));
        }
    }

    // The siege and the entity region can reach disk in either order.
    private final Map<UUID, Snapshot> snapshots = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();
    private boolean recovering;

    boolean hasSnapshot(long battle, UUID enemy) {
        var saved = snapshots.get(enemy);
        return saved != null && saved.battle() == battle;
    }

    boolean accepts(long battle, UUID enemy, String dimension, CompoundTag persistent) {
        var saved = snapshots.get(enemy);
        return saved == null || saved.battle() != battle || saved.matches(dimension, persistent);
    }

    boolean removed(Siege siege, long battle, UUID enemy, RemovalReason reason, Supplier<CompoundTag> snapshot) {
        if (!reason.shouldDestroy() || !siege.tracksEnemy(battle, enemy)) return false;
        var prior = snapshots.get(enemy);
        if (prior != null && prior.battle() == battle && prior.removed()) return false;
        snapshots.put(enemy, new Snapshot(battle, snapshot.get().copy(), true));
        pending.add(enemy);
        return true;
    }

    boolean remember(Siege siege, long battle, UUID enemy, CompoundTag persistent, Supplier<CompoundTag> snapshot) {
        if (!siege.tracksEnemy(battle, enemy)) return false;
        var prior = snapshots.get(enemy);
        if (prior != null && prior.battle() == battle && prior.removed()) return false;
        var state = snapshot.get().copy();
        if (prior != null && prior.battle() == battle && prior.state().equals(state)) return false;
        // A counter can repeat when only one of the two files rolls back.
        persistent.putUUID(REVISION, UUID.randomUUID());
        state.put("NeoForgeData", persistent.copy());
        snapshots.put(enemy, new Snapshot(battle, state, false));
        pending.remove(enemy);
        return true;
    }

    void forget(UUID id) {
        snapshots.remove(id);
        pending.remove(id);
    }

    void clear() {
        snapshots.clear();
        pending.clear();
    }

    boolean pendingIn(Siege.DefenceArea area) {
        for (var id : pending) {
            var state = snapshots.get(id).state();
            if (!"minecraft:overworld".equals(state.getString("Dimension"))) continue;
            var pos = state.getList("Pos", Tag.TAG_DOUBLE);
            if (pos.size() != 3) continue;
            int x = (int) Math.floor(pos.getDouble(0)) >> 4;
            int z = (int) Math.floor(pos.getDouble(2)) >> 4;
            if (x >= area.minChunkX() && x <= area.maxChunkX() && z >= area.minChunkZ() && z <= area.maxChunkZ()) {
                return true;
            }
        }
        return false;
    }

    boolean recover(Siege siege, World world) {
        if (recovering || pending.isEmpty()) return false;
        recovering = true;
        try {
            boolean changed = false;
            for (var enemy : List.copyOf(pending)) {
                if (recoverOne(siege, world, enemy)) changed = true;
            }
            return changed;
        } finally {
            recovering = false;
        }
    }

    private boolean recoverOne(Siege siege, World world, UUID enemy) {
        var saved = snapshots.get(enemy);
        if (saved == null || !siege.canRecoverEnemy(saved.battle(), enemy)) return false;
        if (world.present(enemy)) {
            pending.remove(enemy);
            return false;
        }
        var state = saved.state();
        var pos = state.getList("Pos", Tag.TAG_DOUBLE);
        if (pos.size() != 3 || !world.ready(state.getString("Dimension"),
                (int) Math.floor(pos.getDouble(0)) >> 4, (int) Math.floor(pos.getDouble(2)) >> 4)) return false;
        if (!siege.canRecoverEnemy(saved.battle(), enemy) || snapshots.get(enemy) != saved) return false;
        var replacement = state.copy();
        var data = replacement.getCompound("NeoForgeData");
        data.putUUID(REVISION, UUID.randomUUID());
        replacement.put("NeoForgeData", data);
        if (!world.restore(enemy, replacement.copy())) return false;
        if (snapshots.replace(enemy, saved, new Snapshot(saved.battle(), replacement, false))) pending.remove(enemy);
        return true;
    }

    void save(Siege siege, CompoundTag tag) {
        var lost = new ListTag();
        var live = new ListTag();
        snapshots.forEach((id, snapshot) -> {
            if (siege.tracksEnemy(snapshot.battle(), id)) {
                (snapshot.removed() ? lost : live).add(snapshot.state().copy());
            }
        });
        if (!lost.isEmpty()) tag.put("missingEnemies", lost);
        if (!live.isEmpty()) tag.put("liveEnemies", live);
    }

    void load(Siege siege, CompoundTag tag) {
        load(siege, tag.getList("liveEnemies", Tag.TAG_COMPOUND), false);
        load(siege, tag.getList("missingEnemies", Tag.TAG_COMPOUND), true);
    }

    private void load(Siege siege, ListTag list, boolean removed) {
        for (var entry : list) {
            var state = (CompoundTag) entry;
            if (!state.hasUUID("UUID")) continue;
            var id = state.getUUID("UUID");
            if (!siege.tracksEnemy(siege.battleId(), id)) continue;
            snapshots.put(id, new Snapshot(siege.battleId(), state.copy(), removed));
            pending.add(id);
        }
    }
}
