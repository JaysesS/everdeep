package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Isolation;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashSet;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

record StrandedEnemy(Function<Cell, Isolation.Space> inspect, Consumer<Vec3> relocate, Consumer<Cell> showPortal) {
    static StrandedEnemy in(ServerLevel level, Siege.View view, Mob mob) {
        var defenders = new HashSet<Cell>();
        for (var player : level.players()) {
            if (player.isAlive() && !player.isSpectator() && !player.isCreative() && view.livingDefender(player.getUUID())) {
                defenders.add(SiegeData.cell(player.blockPosition()));
            }
        }
        return new StrandedEnemy(part -> {
            if (defenders.contains(part)) return Isolation.Space.ACCESSIBLE;
            var pos = SiegeData.pos(part);
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return Isolation.Space.WALL;
            var chunk = level.getChunkSource().getChunkNow(part.x() >> 4, part.z() >> 4);
            if (chunk == null) return Isolation.Space.UNKNOWN;
            if (part.y() > chunk.getHeight(Heightmap.Types.WORLD_SURFACE, part.x() & 15, part.z() & 15)) {
                return Isolation.Space.ACCESSIBLE;
            }
            var block = chunk.getBlockState(pos);
            return Isolation.Space.block(block.getDestroySpeed(level, pos), block.isCollisionShapeFullBlock(level, pos));
        }, feet -> {
            mob.stopRiding();
            mob.teleportTo(feet.x, feet.y, feet.z);
            mob.setDeltaMovement(Vec3.ZERO);
            mob.resetFallDistance();
        }, part -> WaveAttack.showPortal(level, view.center(), part));
    }

    void afterApproach(PathNavigation navigation, SiegeData data, long tick, Assault.Aim aim) {
        var path = navigation.getPath();
        // Ground navigation can report success for a substitute destination on the roof.
        if (path != null && !path.isDone() && path.canReach() && path.getNodeCount() > 1
                && path.getTarget().equals(SiegeData.pos(aim.center()).above())) return;
        data.siege().returnStranded(tick, aim, inspect, exit -> {
            WaveAssault.stop(navigation);
            relocate.accept(Vec3.atBottomCenterOf(SiegeData.pos(exit)));
            data.setDirty();
            showPortal.accept(exit);
        });
    }
}
