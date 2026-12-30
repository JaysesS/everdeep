package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class DefeatReturn {
    static void pending(MinecraftServer server, SiegeData data) {
        var siege = data.siege();
        for (var id : siege.pendingReturns()) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive() || player.isRemoved() || player.wonGame) continue;
            var world = server.overworld();
            var spawn = world.getSharedSpawnPos();
            if (siege.returnAfterDefeat(id, personal(player), SiegeData.cell(spawn),
                    point -> safeFeet(player, point) != null, () -> surface(player, world, spawn),
                    point -> move(player, point))) data.setDirty();
        }
    }

    private static ReturnPoint personal(ServerPlayer player) {
        if (player.getRespawnPosition() == null) return null;
        var key = player.getRespawnDimension();
        if (key != Level.OVERWORLD && key != Level.NETHER && key != Level.END) return null;
        if (player.server.getLevel(key) == null) return null;
        var respawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
        if (respawn.missingRespawnBlock()) return null;
        return new ReturnPoint(SiegePlayers.dimension(respawn.newLevel()), SiegeData.cell(BlockPos.containing(respawn.pos())));
    }

    private static ServerLevel destination(MinecraftServer server, ReturnPoint point) {
        return switch (point.dimension()) {
            case OVERWORLD -> server.overworld();
            case NETHER -> server.getLevel(Level.NETHER);
            case END -> server.getLevel(Level.END);
            default -> null;
        };
    }

    static boolean firmFloor(boolean sturdyBelow, double height) {
        return sturdyBelow && height == 0;
    }

    private static Vec3 safeFeet(ServerPlayer player, ReturnPoint point) {
        var level = destination(player.server, point);
        var pos = SiegeData.pos(point.feet());
        if (level == null || level.isOutsideBuildHeight(pos.below()) || level.isOutsideBuildHeight(pos.above())
                || !level.getWorldBorder().isWithinBounds(pos)) return null;
        if (!level.getFluidState(pos.below()).isEmpty() || unsafe(level, pos) || unsafe(level, pos.above())) return null;
        var feet = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, pos, true);
        if (feet == null || !firmFloor(level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP),
                feet.y - pos.getY())) return null;
        var box = EntityType.PLAYER.getDimensions().makeBoundingBox(feet);
        if (!level.getEntities(player, box, entity -> entity.isAlive() && !entity.isSpectator()).isEmpty()) return null;
        return feet;
    }

    private static boolean unsafe(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return !state.getFluidState().isEmpty() || state.is(BlockTags.PORTALS)
                || EntityType.PLAYER.isBlockDangerous(state) || state.is(Blocks.POINTED_DRIPSTONE);
    }

    static boolean ready(BlockPos pos, BiPredicate<Integer, Integer> visible, Runnable request) {
        // Include adjacent sections for entities crossing the edge of a chunk.
        for (int x = (pos.getX() - 3) >> 4; x <= (pos.getX() + 3) >> 4; x++) {
            for (int z = (pos.getZ() - 3) >> 4; z <= (pos.getZ() + 3) >> 4; z++) {
                if (visible.test(x, z)) continue;
                request.run();
                return false;
            }
        }
        return true;
    }

    private static boolean loaded(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var source = level.getChunkSource();
        return ready(pos, (x, z) -> {
            var chunk = source.getChunkNow(x, z);
            return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                    && level.areEntitiesLoaded(ChunkPos.asLong(x, z));
        }, () -> source.addRegionTicket(TicketType.POST_TELEPORT, new ChunkPos(pos), 2, player.getId()));
    }

    private static boolean move(ServerPlayer player, ReturnPoint point) {
        var level = destination(player.server, point);
        if (level == null || !loaded(player, level, SiegeData.pos(point.feet()))) return false;
        var feet = safeFeet(player, point);
        if (feet == null) return false;
        if (player.isSleeping()) player.stopSleepInBed(true, true);
        player.teleportTo(level, feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        if (player.level() != level || player.position().distanceToSqr(feet) > 0.01) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        player.clearFire();
        return true;
    }

    private static ReturnPoint surface(ServerPlayer player, ServerLevel level, BlockPos spawn) {
        for (var column : BlockPos.withinManhattan(spawn, 8, 0, 8)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            var top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
            var point = new ReturnPoint(Siege.Dimension.OVERWORLD, SiegeData.cell(top));
            if (safeFeet(player, point) != null) return point;
        }
        // No usable ground near spawn. Only build in empty space above the surface.
        for (var column : BlockPos.withinManhattan(spawn, 12, 0, 12)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            var top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column);
            var floor = column.atY(Math.max(top.getY() + 2, spawn.getY()));
            if (level.isOutsideBuildHeight(floor.above(2))) continue;
            if (!loaded(player, level, floor)) return null;
            var area = new AABB(floor).inflate(1, 0, 1).expandTowards(0, 2, 0);
            if (!level.getEntities(null, area).isEmpty()) continue;
            if (BlockPos.betweenClosedStream(floor.offset(-1, 0, -1), floor.offset(1, 2, 1))
                    .anyMatch(pos -> !level.getWorldBorder().isWithinBounds(pos) || !level.isEmptyBlock(pos))) continue;
            for (var block : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 0, 1))) {
                level.setBlock(block, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            return new ReturnPoint(Siege.Dimension.OVERWORLD, SiegeData.cell(floor.above()));
        }
        return null;
    }
}
