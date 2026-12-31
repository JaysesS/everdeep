package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.siege.Breach;
import dev.jayse.everdeep.siege.Cell;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

class SiegeWalls implements Breach.World {
    private final Level level;
    private final Consumer<ClientboundBlockDestructionPacket> clearInDimension;
    private final Map<Cell, Integer> cracks = new HashMap<>();
    private int nextId = -1;
    private boolean breaking;

    SiegeWalls(Level level, Consumer<ClientboundBlockDestructionPacket> clearInDimension) {
        this.level = level;
        this.clearInDimension = clearInDimension;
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
    public void cracks(Cell part, int stage) {
        // Vanilla indexes crack animations by breaker, including a player's independent mining progress.
        if (stage < 0) {
            var id = cracks.remove(part);
            if (id != null) clear(part, id);
        } else {
            int id = cracks.computeIfAbsent(part, ignored -> nextId--);
            level.destroyBlockProgress(id, SiegeData.pos(part), stage);
        }
    }

    void changed(SiegeData data, Cell part) {
        if (data.siege().replaced(part, this)) data.setDirty();
    }

    void refresh(SiegeData data) {
        data.siege().breaches().forEach((part, damage) -> {
            if (!level.isLoaded(SiegeData.pos(part))) return;
            if (damage.block().equals(block(part))) cracks(part, damage.stage());
            else changed(data, part);
        });
    }

    void clear() {
        cracks.forEach(this::clear);
        cracks.clear();
    }

    private void clear(Cell part, int id) {
        // A defender may have moved beyond the 32-block broadcast radius since the last hit.
        clearInDimension.accept(new ClientboundBlockDestructionPacket(id, SiegeData.pos(part), -1));
    }

    @Override
    public boolean removeWithoutDrops(Cell part) {
        breaking = true;
        try {
            return level.destroyBlock(SiegeData.pos(part), false);
        } finally {
            breaking = false;
        }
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
