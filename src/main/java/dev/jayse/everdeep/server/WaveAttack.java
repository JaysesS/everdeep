package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;

final class WaveAttack {
    private static final String WAVE = "everdeep_wave";
    private static final String BATTLE = "everdeep_battle";

    static EntityType<? extends Mob> type(Wave.Enemy enemy) {
        return switch (enemy) {
            case ZOMBIE -> EntityType.ZOMBIE;
            case SKELETON -> EntityType.SKELETON;
            case SPIDER -> EntityType.SPIDER;
        };
    }

    static UUID spawn(ServerLevel level, Siege.View battle, Wave.Group group, long battleId) {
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
            // Vanilla group initialization could add unannounced riders.
            if (group.enemy() == Wave.Enemy.SKELETON) {
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            }
            mob.setCustomName(SiegeMessages.enemy(group.enemy(), battle.wave().number()));
            mob.setPersistenceRequired();
            mob.addTag(WAVE);
            mob.getPersistentData().putLong(BATTLE, battleId);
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
        for (var entity : data.battleEntities.loaded()) {
            if (entity instanceof Mob && entity.isAlive() && entity.getTags().contains(WAVE)
                    && entity.getPersistentData().getInt(WAVE) == battle.wave().number()) {
                var dimension = SiegePlayers.dimension(entity.level());
                loaded.computeIfAbsent(dimension, ignored -> new HashSet<>()).add(entity.getUUID());
            }
        }
        data.restoreEnemies(loaded, SiegePlayers.online(level.getServer()));
    }

    private static long battleOf(Entity entity) {
        if (entity instanceof Projectile) return entity.getPersistentData().getLong(BATTLE);
        if (!(entity instanceof Mob) || !entity.getTags().contains(WAVE)) return Siege.NO_BATTLE;
        // Mobs saved before format 4 belong to the battle active during migration.
        return Math.max(Siege.FIRST_BATTLE, entity.getPersistentData().getLong(BATTLE));
    }

    static void trackAttack(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var entity = event.getEntity();
        if (entity instanceof Projectile projectile && !event.loadedFromDisk()
                && projectile.getOwner() instanceof Mob source && battleOf(source) != Siege.NO_BATTLE) {
            projectile.getPersistentData().putLong(BATTLE, battleOf(source));
        }
        long id = battleOf(entity);
        if (id == Siege.NO_BATTLE) return;
        var data = SiegeData.get(level.getServer());
        if (data.readable() && !data.battleEntities.join(entity, id, data.siege())) event.setCanceled(true);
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
        if (event.getEntity().level() instanceof ServerLevel level && SiegePause.active(level.getServer())) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        if (SiegePause.restricted(player)) {
            event.setCanceled(true);
            return;
        }
        var entity = event.getEntity();
        if (!entity.getTags().contains(WAVE)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var damage = data.siege().damageToEnemy(entity.getUUID(), event.getAmount());
        event.setAmount((float) damage);
    }

    static void approach(ServerLevel level, SiegeData data, List<Participant> online) {
        var battle = data.siege().view().orElseThrow();
        var attacks = new ArrayList<CoreAttack>();
        var center = SiegeData.pos(battle.center());
        var area = new AABB(center).inflate(Siege.DEFENCE_RADIUS, level.getHeight(), Siege.DEFENCE_RADIUS);
        for (var mob : level.getEntitiesOfClass(Mob.class, area,
                entity -> entity.getTags().contains(WAVE) && entity.getPersistentData().getInt(WAVE) == battle.wave().number())) {
            var target = mob.getTarget();
            var activeTarget = target != null && target.isAlive() && !target.isSpectator() ? target.getUUID() : null;
            if (!mob.isAlive() || !battle.canAttackCore(mob.getUUID(), activeTarget)) continue;
            if (target != null) {
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
            var eye = mob.getEyePosition();
            attacks.add(new CoreAttack(mob.getUUID(), activeTarget, eye.x, eye.y, eye.z, part -> {
                var pos = SiegeData.pos(part);
                if (!(level.getBlockState(pos).getBlock() instanceof CoreBlock)) return false;
                var hit = level.clip(new ClipContext(eye, Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mob));
                return hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos());
            }));
            if (mob.getNavigation().isDone()) {
                mob.getNavigation().moveTo(center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5, 1);
            }
        }
        var hits = data.siege().strikeCore(level.getGameTime(), attacks, online);
        if (!hits.isEmpty()) {
            data.setDirty();
            hits.forEach((id, part) -> {
                if (level.getEntity(id) instanceof Mob mob) {
                    mob.getLookControl().setLookAt(part.x() + 0.5, part.y() + 0.5, part.z() + 0.5);
                    mob.swing(InteractionHand.MAIN_HAND);
                }
            });
        }
    }
}
