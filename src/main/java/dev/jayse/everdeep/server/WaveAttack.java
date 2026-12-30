package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;

final class WaveAttack {
    private static final String WAVE = "everdeep_wave";

    static EntityType<? extends Mob> type(Wave.Enemy enemy) {
        return switch (enemy) {
            case ZOMBIE -> EntityType.ZOMBIE;
        };
    }

    static UUID spawn(ServerLevel level, Siege.View battle, Wave.Group group) {
        var center = SiegeData.pos(battle.center());
        int offset = group.direction() == Wave.From.NORTH ? -48 : 48;
        var approach = center.offset(0, 0, offset);
        var mob = type(group.enemy()).create(level);
        if (mob == null) return null;

        for (var column : BlockPos.spiralAround(approach, 12, Direction.EAST, Direction.SOUTH)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            var feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (!level.isInWorldBounds(feet.above()) || !level.getFluidState(feet).isEmpty()
                    || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) continue;
            mob.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0, 0);
            if (!level.noCollision(mob) || !level.isUnobstructed(mob)) continue;
            mob.setPersistenceRequired();
            mob.addTag(WAVE);
            mob.getPersistentData().putInt(WAVE, battle.wave().number());
            return level.addFreshEntity(mob) ? mob.getUUID() : null;
        }
        return null;
    }

    static void loadPreviousBattle(ServerLevel level, SiegeData data, Siege.View battle) {
        var area = battle.defenceArea();
        for (int x = area.minChunkX(); x <= area.maxChunkX(); x++) {
            for (int z = area.minChunkZ(); z <= area.maxChunkZ(); z++) {
                if (!level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return;
            }
        }
        var loaded = new EnumMap<Siege.Dimension, Set<UUID>>(Siege.Dimension.class);
        for (var world : level.getServer().getAllLevels()) {
            var enemies = loaded.computeIfAbsent(SiegePlayers.dimension(world), ignored -> new HashSet<>());
            for (var entity : world.getAllEntities()) {
                if (entity instanceof Mob && entity.isAlive() && entity.getTags().contains(WAVE)
                        && entity.getPersistentData().getInt(WAVE) == battle.wave().number()) {
                    enemies.add(entity.getUUID());
                }
            }
        }
        data.restoreEnemies(loaded, SiegePlayers.online(level.getServer()));
    }

    static void keepWaveMobs(MobDespawnEvent event) {
        if (event.getEntity().getTags().contains(WAVE)) {
            event.setResult(MobDespawnEvent.Result.DENY);
        }
    }

    static void onConversion(LivingConversionEvent.Pre event) {
        if (event.getEntity().getTags().contains(WAVE)) event.setCanceled(true);
    }

    static void onDeath(LivingDropsEvent event) {
        var entity = event.getEntity();
        if (!entity.getTags().contains(WAVE) || !(entity.level() instanceof ServerLevel level)) return;
        var data = SiegeData.get(level.getServer());
        if (data.readable() && data.siege().enemyDied(entity.getUUID(), SiegePlayers.online(level.getServer()))) data.setDirty();
    }

    static void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        var entity = event.getEntity();
        if (!entity.getTags().contains(WAVE)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var damage = data.siege().damageToEnemy(entity.getUUID(), event.getAmount());
        event.setAmount((float) damage);
    }

    static void approach(ServerLevel level, Siege.View battle) {
        var center = SiegeData.pos(battle.center());
        var area = new AABB(center).inflate(Siege.DEFENCE_RADIUS, level.getHeight(), Siege.DEFENCE_RADIUS);
        for (var mob : level.getEntitiesOfClass(Mob.class, area,
                entity -> entity.getTags().contains(WAVE) && entity.getPersistentData().getInt(WAVE) == battle.wave().number())) {
            if (mob.getTarget() == null && mob.getNavigation().isDone()) {
                mob.getNavigation().moveTo(center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5, 1);
            }
        }
    }
}
