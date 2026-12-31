package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

public record WaveRecovery(MinecraftServer server, Siege siege) implements MissingEnemies.World {
    public static void beforeRemoval(Entity entity, RemovalReason reason) {
        if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !mob.isAlive()) return;
        long battle = WaveAttack.battleOf(mob);
        if (battle == Siege.NO_BATTLE) return;
        var data = SiegeData.get(level.getServer());
        if (data.readable() && data.battleEntities.leaving(mob, data, battle, mob.getUUID(), reason, () -> snapshot(mob))) {
            data.setDirty();
        }
    }

    static void checkpoint(SiegeData data) {
        for (var entity : data.battleEntities.loaded()) {
            if (entity instanceof Mob mob && mob.isAlive() && mob.isAddedToLevel()) {
                data.missing.remember(data.siege(), WaveAttack.battleOf(mob), mob.getUUID(), () -> snapshot(mob));
            }
        }
    }

    private static CompoundTag snapshot(Mob mob) {
        var state = mob.saveWithoutId(new CompoundTag());
        state.putString("id", EntityType.getKey(mob.getType()).toString());
        state.putString("Dimension", mob.level().dimension().location().toString());
        state.remove("Passengers");
        return state;
    }

    @Override
    public boolean present(UUID id) {
        for (var level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof Mob mob && mob.isAlive() && WaveAttack.battleOf(mob) == siege.battleId()) {
                return true;
            }
        }
        return false;
    }

    private ServerLevel origin(String dimension) {
        for (var level : server.getAllLevels()) {
            if (level.dimension().location().toString().equals(dimension)) return level;
        }
        return null;
    }

    @Override
    public boolean ready(String dimension, int chunkX, int chunkZ) {
        var level = origin(dimension);
        return level != null && WaveAttack.loaded(level, chunkX, chunkZ);
    }

    @Override
    public boolean restore(UUID id, CompoundTag state) {
        var level = origin(state.getString("Dimension"));
        if (level == null) return false;
        var entity = EntityType.create(state, level).orElse(null);
        if (!(entity instanceof Mob mob) || !id.equals(mob.getUUID()) || !mob.isAlive()) return false;
        return siege.canRecoverEnemy(WaveAttack.battleOf(mob), id) && level.addFreshEntity(mob) && mob.isAlive();
    }
}
