package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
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

    public interface Registered {
        boolean everdeep$registered();
    }

    record Live(long battle, UUID enemy, boolean registered, CompoundTag persistent,
                Supplier<CompoundTag> snapshot) {}

    static List<Live> living(List<Entity> tracked) {
        var living = new ArrayList<Live>();
        for (var entity : tracked) {
            if (entity instanceof Mob mob && mob.isAlive()) {
                living.add(new Live(WaveAttack.battleOf(mob), mob.getUUID(), ((Registered) mob).everdeep$registered(),
                        mob.getPersistentData(), () -> snapshot(mob)));
            }
        }
        return living;
    }

    static void checkpoint(SiegeData data, List<Live> living) {
        for (var mob : living) {
            if (!mob.registered()) continue;
            data.missing.remember(data.siege(), mob.battle(), mob.enemy(), () -> {
                // The next entity save must identify this exact siege checkpoint.
                var persistent = mob.persistent();
                persistent.putLong(MissingEnemies.REVISION, persistent.getLong(MissingEnemies.REVISION) + 1);
                return mob.snapshot().get();
            });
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
