package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;

final class WaveAttack {
    private static final String WAVE = "everdeep_wave";

    static EntityType<? extends Mob> type(Wave.Enemy enemy) {
        return switch (enemy) {
            case ZOMBIE -> EntityType.ZOMBIE;
        };
    }

    static boolean spawn(ServerLevel level, Siege.View battle, Wave.Group group) {
        var center = SiegeData.pos(battle.center());
        int offset = group.direction() == Wave.From.NORTH ? -48 : 48;
        var approach = center.offset(0, 0, offset);
        var mob = type(group.enemy()).create(level);
        if (mob == null) return false;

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
            return level.addFreshEntity(mob);
        }
        return false;
    }

    static void keepWaveMobs(MobDespawnEvent event) {
        if (event.getEntity().getTags().contains(WAVE)) {
            event.setResult(MobDespawnEvent.Result.DENY);
        }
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
