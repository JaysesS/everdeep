package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.ReturnPoint.Landing;
import dev.jayse.everdeep.siege.Siege;
import java.util.function.Predicate;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class SafeTravel {
    static BlockPos platformFloor(Level level, BlockPos center, Predicate<BlockPos> returnGate) {
        // A previous attempt may have built the gate and only part of the portal frames.
        int top = top(level, center, Heightmap.Types.WORLD_SURFACE).getY();
        for (int y = top - 1; y > level.getMinBuildHeight(); y--) {
            if (returnGate.test(center.atY(y))) return center.atY(y - 1);
        }
        int y = level.getMinBuildHeight();
        for (var pos : BlockPos.betweenClosed(center.offset(-MiningPortals.WEST, 0, -MiningPortals.DEPTH),
                center.offset(MiningPortals.EAST, 0, MiningPortals.DEPTH))) {
            if (!level.getWorldBorder().isWithinBounds(pos)) return null;
            y = Math.max(y, top(level, pos, Heightmap.Types.WORLD_SURFACE).getY());
        }
        return y + MiningPortals.HEIGHT >= level.getMaxBuildHeight() ? null : center.atY(y);
    }

    static ServerLevel destination(MinecraftServer server, Siege.Dimension dimension) {
        return switch (dimension) {
            case OVERWORLD -> server.overworld();
            case NETHER -> server.getLevel(Level.NETHER);
            case END -> server.getLevel(Level.END);
            case MINING -> server.getLevel(MiningGate.WORLD);
            default -> null;
        };
    }

    static Landing inspect(ServerPlayer player, ReturnPoint point) {
        var level = destination(player.server, point.dimension());
        var pos = SiegeData.pos(point.feet());
        if (level == null || level.isOutsideBuildHeight(pos.below()) || level.isOutsideBuildHeight(pos.above())
                || !level.getWorldBorder().isWithinBounds(pos)) return Landing.BLOCKED;
        if (!level.getFluidState(pos.below()).isEmpty() || unsafe(level, pos) || unsafe(level, pos.above())) {
            return Landing.BLOCKED;
        }
        var feet = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, pos, true);
        if (feet == null) return Landing.BLOCKED;
        var box = EntityType.PLAYER.getDimensions().makeBoundingBox(feet);
        boolean sturdy = level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
        boolean occupied = !level.getEntities(player, box, entity -> entity.isAlive() && !entity.isSpectator()).isEmpty();
        return new Landing(sturdy, feet.y - pos.getY(), loaded(player, level, pos), occupied);
    }

    private static boolean unsafe(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return !state.getFluidState().isEmpty() || state.is(BlockTags.PORTALS)
                || EntityType.PLAYER.isBlockDangerous(state) || state.is(Blocks.POINTED_DRIPSTONE);
    }

    static boolean loaded(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var source = level.getChunkSource();
        // Include adjacent sections for entities crossing the edge of a chunk.
        for (int x = (pos.getX() - 3) >> 4; x <= (pos.getX() + 3) >> 4; x++) {
            for (int z = (pos.getZ() - 3) >> 4; z <= (pos.getZ() + 3) >> 4; z++) {
                var chunk = source.getChunkNow(x, z);
                if (chunk == null || !chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                        || !level.areEntitiesLoaded(ChunkPos.asLong(x, z))) {
                    source.addRegionTicket(TicketType.POST_TELEPORT, new ChunkPos(pos), 2, player.getId());
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean canMove(ServerPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.wonGame && !SiegePause.active(player.server);
    }

    static boolean move(ServerPlayer player, ReturnPoint point) {
        var level = destination(player.server, point.dimension());
        if (level == null) return false;
        var feet = SiegeData.pos(point.feet()).getBottomCenter();
        if (player.isSleeping()) player.stopSleepInBed(true, true);
        if (!canMove(player)) return false;
        player.teleportTo(level, feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        if (player.level() != level || player.position().distanceToSqr(feet) > 0.01) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        return true;
    }

    private static BlockPos top(Level level, BlockPos pos, Heightmap.Types type) {
        var chunk = level.getChunkAt(pos);
        return pos.atY(chunk.getHeight(type, pos.getX() & 15, pos.getZ() & 15) + 1);
    }

    static ReturnPoint.Surface surface(ServerPlayer player, ServerLevel level, BlockPos spawn) {
        for (var column : BlockPos.withinManhattan(spawn, 8, 0, 8)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            var top = top(level, column, Heightmap.Types.MOTION_BLOCKING);
            var point = new ReturnPoint(Siege.Dimension.OVERWORLD, SiegeData.cell(top));
            if (inspect(player, point).possible()) return new ReturnPoint.Surface(point, false);
        }
        // No usable ground near spawn. Only build in empty space above the surface.
        for (var column : BlockPos.withinManhattan(spawn, 12, 0, 12)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            var top = top(level, column, Heightmap.Types.WORLD_SURFACE);
            var floor = column.atY(Math.max(top.getY() + 2, spawn.getY()));
            if (level.isOutsideBuildHeight(floor.above(2))) continue;
            if (!loaded(player, level, floor)) return new ReturnPoint.Surface(null, true);
            var area = new AABB(floor).inflate(1, 0, 1).expandTowards(0, 2, 0);
            if (!level.getEntities(null, area).isEmpty()) continue;
            if (BlockPos.betweenClosedStream(floor.offset(-1, 0, -1), floor.offset(1, 2, 1))
                    .anyMatch(pos -> !level.getWorldBorder().isWithinBounds(pos) || !level.isEmptyBlock(pos))) continue;
            if (!canMove(player)) return new ReturnPoint.Surface(null, true);
            for (var block : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 0, 1))) {
                level.setBlock(block, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            var point = new ReturnPoint(Siege.Dimension.OVERWORLD, SiegeData.cell(floor.above()));
            return new ReturnPoint.Surface(point, false);
        }
        return new ReturnPoint.Surface(null, false);
    }
}
