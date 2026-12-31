package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

class SiegeWalls implements Breach.World {
    record Viewer(Vec3 position, Consumer<ClientboundBlockDestructionPacket> send) {}

    private final Level level;
    private final Supplier<List<Viewer>> viewers;
    private final Map<Cell, Integer> cracks = new HashMap<>();
    private int nextId = -1;
    private boolean breaking;

    SiegeWalls(Level level, Supplier<List<Viewer>> viewers) {
        this.level = level;
        this.viewers = viewers;
    }

    @Override
    public Breach.Block block(Cell part) {
        var pos = SiegeData.pos(part);
        var state = level.getBlockState(pos);
        if (state.isAir() || state.getBlock() instanceof CoreBlock) return null;
        return Breach.Block.of(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                state.getDestroySpeed(level, pos));
    }

    @Override
    public void damaged(Cell part, Breach.Damage damage) {
        // Vanilla indexes crack animations by breaker, including a player's independent mining progress.
        int id = cracks.computeIfAbsent(part, ignored -> nextId--);
        int strength = damage.block().strength();
        int stage = (int) (10L * (strength - damage.remaining()) / strength);
        var packet = new ClientboundBlockDestructionPacket(id, SiegeData.pos(part), stage);
        for (var viewer : viewers.get()) {
            if (viewer.position.distanceToSqr(part.x(), part.y(), part.z()) <= 32 * 32) viewer.send.accept(packet);
        }
    }

    @Override
    public void clearDamage(Cell part) {
        var id = cracks.remove(part);
        if (id != null) clear(part, id);
    }

    void changed(SiegeData data, Cell part) {
        if (data.siege().replaced(part, this)) data.setDirty();
    }

    void refresh(SiegeData data) {
        data.siege().breaches().forEach((part, damage) -> {
            if (!level.isLoaded(SiegeData.pos(part))) return;
            if (damage.block().equals(block(part))) damaged(part, damage);
            else changed(data, part);
        });
    }

    void clear() {
        cracks.forEach(this::clear);
        cracks.clear();
    }

    private void clear(Cell part, int id) {
        // A defender may have moved beyond the 32-block broadcast radius since the last hit.
        var packet = new ClientboundBlockDestructionPacket(id, SiegeData.pos(part), -1);
        for (var viewer : viewers.get()) viewer.send.accept(packet);
    }

    @Override
    public boolean removeWithoutDrops(Cell part) {
        breaking = true;
        try {
            var target = SiegeData.pos(part);
            var neighbors = supportedNeighbors(target);
            if (!level.destroyBlock(target, false)) return false;
            // Some blocks wait until their next scheduled tick before dropping themselves.
            var pending = new ArrayDeque<>(neighbors);
            while (!pending.isEmpty()) {
                var pos = pending.remove();
                if (unsupported(pos)) {
                    var dependents = supportedNeighbors(pos);
                    if (level.destroyBlock(pos, false)) pending.addAll(dependents);
                } else {
                    pending.addAll(weakenScaffolding(pos));
                }
            }
            return true;
        } finally {
            breaking = false;
        }
    }

    List<BlockPos> supportedNeighbors(BlockPos pos) {
        var supported = new ArrayList<BlockPos>(6);
        for (var direction : Direction.values()) {
            var neighbor = pos.relative(direction);
            if (!unsupported(neighbor)) supported.add(neighbor);
        }
        return supported;
    }

    boolean unsupported(BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        var state = level.getBlockState(pos);
        return !state.isAir() && !(state.getBlock() instanceof CoreBlock) && state.getDestroySpeed(level, pos) >= 0
                && !state.canSurvive(level, pos);
    }

    List<BlockPos> weakenScaffolding(BlockPos pos) {
        if (!level.isLoaded(pos)) return List.of();
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ScaffoldingBlock)) return List.of();
        int distance = ScaffoldingBlock.getDistance(level, pos);
        if (distance <= state.getValue(ScaffoldingBlock.DISTANCE)) return List.of();
        var dependents = supportedNeighbors(pos);
        return level.setBlock(pos, state.setValue(ScaffoldingBlock.DISTANCE, distance), Block.UPDATE_ALL)
                ? dependents : List.of();
    }

    static void secondaryDrops(BlockDropsEvent event) {
        var world = event.getLevel();
        if (event.getBreaker() != null || world.dimension() != Level.OVERWORLD) return;
        var server = world.getServer();
        if (server.isSameThread() && server.overworld() == world) SiegeData.get(server).walls(world).onDrops(event);
    }

    void onDrops(BlockDropsEvent event) {
        // A neighbor update can break the other half of a door with drops enabled.
        if (breaking) event.setCanceled(true);
    }
}
