package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.GolemCombat;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.waves.BreachGolem;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;

final class WaveAttack {
    private static final String WAVE = "everdeep_wave";
    private static final String BATTLE = "everdeep_battle";
    private static final ResourceLocation MINI_HEALTH = ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "mini_boss_health");
    private static final ResourceLocation RUSH_SPEED = ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "rush_speed");
    private static final ResourceKey<MobEffect> FIRE_RESISTANCE = ResourceKey.create(Registries.MOB_EFFECT,
            ResourceLocation.withDefaultNamespace("fire_resistance"));

    static EntityType<? extends Mob> type(Wave.Enemy enemy) {
        return switch (enemy) {
            case ZOMBIE, FIRE_ZOMBIE -> EntityType.ZOMBIE;
            case SKELETON -> EntityType.SKELETON;
            case SPIDER -> EntityType.SPIDER;
            case BREACH_GOLEM -> Everdeep.BREACH_GOLEM.get();
        };
    }

    static boolean loaded(ServerLevel level, int x, int z) {
        var chunk = level.getChunkSource().getChunkNow(x, z);
        return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)
                && level.areEntitiesLoaded(ChunkPos.asLong(x, z));
    }

    static Wave.Lava lavaSurface(Level level, Cell column) {
        var pos = SiegeData.pos(column);
        if (!level.getWorldBorder().isWithinBounds(pos)) return null;
        var top = SafeTravel.top(level, pos, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES).below();
        if (!level.isInWorldBounds(top)) return null;
        var fluid = level.getFluidState(top);
        return fluid.is(FluidTags.LAVA) ? new Wave.Lava(top.getY(), fluid.isSource()) : null;
    }

    static Cell surface(Level level, Cell column) {
        var pos = SiegeData.pos(column);
        var border = level.getWorldBorder();
        if (!border.isWithinBounds(pos)) return null;
        var feet = SafeTravel.top(level, pos, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES);
        var floor = feet.below();
        if (!level.isInWorldBounds(floor) || !level.isInWorldBounds(feet.above())
                || !level.isStateAtPosition(floor, block -> block.isFaceSturdy(level, floor, Direction.UP))
                || level.containsAnyLiquid(new AABB(floor))) return null;
        // Allow both a spider's width and a skeleton's height at the shared opening.
        var space = new AABB(feet).inflate(0.2, 0, 0.2).expandTowards(0, 1, 0);
        if (!border.isWithinBounds(space) || level.containsAnyLiquid(space) || !level.noCollision(space)
                || !level.isUnobstructed(null, Shapes.create(space))) {
            return null;
        }
        return SiegeData.cell(feet);
    }

    static void showPortal(ServerLevel level, Cell center, Cell feet) {
        boolean acrossX = Math.abs(feet.z() - center.z()) >= Math.abs(feet.x() - center.x());
        double x = feet.x() + 0.5;
        double z = feet.z() + 0.5;
        for (var player : level.players()) {
            // The core is normally outside the standard 32-block particle range.
            for (int side : new int[]{-1, 1}) {
                level.sendParticles(player, ParticleTypes.REVERSE_PORTAL, true,
                        x + (acrossX ? side * 1.6 : 0), feet.y() + 2, z + (acrossX ? 0 : side * 1.6),
                        48, 0.12, 1, 0.12, 0.035);
                level.sendParticles(player, ParticleTypes.PORTAL, true,
                        x, feet.y() + 2 + side * 1.8, z, 32, acrossX ? 0.8 : 0.1, 0.1, acrossX ? 0.1 : 0.8, 0.04);
            }
        }
    }

    static boolean prepare(Wave.Group group, AttributeInstance health, Consumer<Float> setHealth,
                           BiPredicate<ResourceKey<MobEffect>, Integer> applyEffect) {
        if (group.fireResistant() && !applyEffect.test(FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION)) return false;
        if (group.rank() == Wave.Rank.MINI_BOSS && !health.hasModifier(MINI_HEALTH)) {
            health.addPermanentModifier(new AttributeModifier(MINI_HEALTH, group.healthMultiplier() - 1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            setHealth.accept((float) health.getValue());
        }
        return true;
    }

    static void accelerate(Wave wave, AttributeInstance speed) {
        if (wave.rushPercent() <= 0 || speed.hasModifier(RUSH_SPEED)) return;
        speed.addPermanentModifier(new AttributeModifier(RUSH_SPEED, wave.rushPercent() / 100.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    static UUID spawn(ServerLevel level, Siege.View battle, Wave.Group group, Cell feet, long battleId) {
        var mob = type(group.enemy()).create(level);
        if (mob == null) return null;
        mob.moveTo(feet.x() + 0.5, feet.y(), feet.z() + 0.5, 0, 0);
        if (!level.noCollision(mob) || !level.isUnobstructed(mob)) return null;
        // Vanilla group initialization could add unannounced riders.
        if (group.enemy() == Wave.Enemy.SKELETON) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        }
        if (!prepare(group, mob.getAttribute(Attributes.MAX_HEALTH), mob::setHealth, (key, duration) -> {
            var effect = BuiltInRegistries.MOB_EFFECT.getHolderOrThrow(key);
            return mob.addEffect(new MobEffectInstance(effect, duration)) && mob.hasEffect(effect);
        })) return null;
        accelerate(battle.wave(), mob.getAttribute(Attributes.MOVEMENT_SPEED));
        mob.setCustomName(SiegeMessages.enemy(group, battle.wave().number()));
        mob.setPersistenceRequired();
        mob.addTag(WAVE);
        mob.getPersistentData().putLong(BATTLE, battleId);
        mob.getPersistentData().putInt(WAVE, battle.wave().number());
        if (!level.addFreshEntity(mob) || !mob.isAlive()) return null;
        if (mob instanceof BreachGolem golem) GolemPulse.arrive(level, golem);
        return mob.getUUID();
    }

    static void loadPreviousBattle(ServerLevel level, SiegeData data, Siege.View battle) {
        if (!battle.defenceArea().fullyLoaded((x, z) -> loaded(level, x, z))) return;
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

    static long battleOf(Entity entity) {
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
        if (!data.readable()) return;
        boolean accepted = event.loadedFromDisk() && entity instanceof Mob
                ? data.battleEntities.joinSavedEnemy(entity, id, entity.getUUID(), level.dimension().location().toString(),
                        entity.getPersistentData().getLong(MissingEnemies.REVISION), data)
                : data.battleEntities.join(entity, id, data.siege());
        if (!accepted) event.setCanceled(true);
        else if (entity instanceof BreachGolem && id == data.siege().battleId() && data.siege().golem().isEmpty()) {
            // In format 5 the boss is identifiable only by the saved entity.
            data.siege().restoreGolem(new GolemCombat(entity.getUUID()));
        }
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
        if (data.readable() && data.siege().enemyDied(entity.getUUID(), SiegePlayers.online(level.getServer()))) {
            data.missing.forget(entity.getUUID());
            data.setDirty();
        }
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
