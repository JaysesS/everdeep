package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

public final class MissingEnemies {
    private record Missing(long battle, CompoundTag state) {}

    private final Map<UUID, Missing> pending = new HashMap<>();
    private boolean recovering;

    public static void beforeRemoval(Entity entity, RemovalReason reason) {
        if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !mob.isAlive()) return;
        long battle = WaveAttack.battleOf(mob);
        if (battle == Siege.NO_BATTLE) return;
        var data = SiegeData.get(level.getServer());
        if (data.readable() && data.missing.removed(data.siege(), battle, mob.getUUID(), reason, () -> {
            var state = mob.saveWithoutId(new CompoundTag());
            state.putString("id", EntityType.getKey(mob.getType()).toString());
            state.putString("Dimension", level.dimension().location().toString());
            state.remove("Passengers");
            return state;
        })) data.setDirty();
    }

    void recover(MinecraftServer server, SiegeData data) {
        if (recover(data.siege(), (id, tag) -> restore(server, data.siege(), id, tag))) data.setDirty();
    }

    private boolean restore(MinecraftServer server, Siege siege, UUID id, CompoundTag state) {
        ServerLevel origin = null;
        for (var level : server.getAllLevels()) {
            var existing = level.getEntity(id);
            if (existing != null) {
                return existing instanceof Mob && existing.isAlive() && WaveAttack.battleOf(existing) == siege.battleId();
            }
            if (level.dimension().location().toString().equals(state.getString("Dimension"))) origin = level;
        }
        var pos = state.getList("Pos", Tag.TAG_DOUBLE);
        if (origin == null || pos.size() != 3 || !WaveAttack.loaded(origin,
                (int) Math.floor(pos.getDouble(0)) >> 4, (int) Math.floor(pos.getDouble(2)) >> 4)) return false;
        var entity = EntityType.create(state, origin).orElse(null);
        if (!(entity instanceof Mob mob) || !id.equals(mob.getUUID()) || !mob.isAlive()) return false;
        return siege.canRecoverEnemy(WaveAttack.battleOf(mob), id) && origin.addFreshEntity(mob) && mob.isAlive();
    }

    boolean pending(long battle, UUID enemy) {
        var saved = pending.get(enemy);
        return saved != null && saved.battle() == battle;
    }

    boolean removed(Siege siege, long battle, UUID enemy, RemovalReason reason, Supplier<CompoundTag> snapshot) {
        if (!reason.shouldDestroy() || !siege.tracksEnemy(battle, enemy) || pending(battle, enemy)) return false;
        pending.put(enemy, new Missing(battle, snapshot.get().copy()));
        return true;
    }

    boolean recover(Siege siege, BiPredicate<UUID, CompoundTag> restore) {
        if (recovering || pending.isEmpty()) return false;
        recovering = true;
        try {
            return recoverPending(siege, restore);
        } finally {
            recovering = false;
        }
    }

    private boolean recoverPending(Siege siege, BiPredicate<UUID, CompoundTag> restore) {
        boolean changed = false;
        for (var enemy : List.copyOf(pending.keySet())) {
            var missing = pending.get(enemy);
            if (siege.tracksEnemy(missing.battle(), enemy)) {
                if (!siege.canRecoverEnemy(missing.battle(), enemy)) continue;
                if (!restore.test(enemy, missing.state().copy())) continue;
            }
            pending.remove(enemy);
            changed = true;
        }
        return changed;
    }

    void save(Siege siege, CompoundTag tag) {
        var list = new ListTag();
        pending.forEach((id, missing) -> {
            if (siege.tracksEnemy(missing.battle(), id)) list.add(missing.state().copy());
        });
        if (!list.isEmpty()) tag.put("missingEnemies", list);
    }

    void load(Siege siege, CompoundTag tag) {
        for (var entry : tag.getList("missingEnemies", Tag.TAG_COMPOUND)) {
            var state = (CompoundTag) entry;
            if (!state.hasUUID("UUID")) continue;
            UUID id = state.getUUID("UUID");
            if (siege.tracksEnemy(siege.battleId(), id)) pending.put(id, new Missing(siege.battleId(), state.copy()));
        }
    }
}
