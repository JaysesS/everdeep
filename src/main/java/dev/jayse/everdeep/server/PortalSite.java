package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.MiningPortals.Part;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

record PortalSite(ServerLevel level) implements MiningPortals.Site {
    static void frameDrops(BlockDropsEvent event) {
        if (event.getLevel().dimension() != MiningStorage.WORLD || !event.getState().is(Blocks.OBSIDIAN)) return;
        var data = SiegeData.get(event.getLevel().getServer());
        if (!data.readable()) return;
        var gate = data.siege().expeditions().exit();
        if (gate != null && MiningPortals.frame(gate, SiegeData.cell(event.getPos()))) event.setCanceled(true);
    }

    @Override
    public boolean inside(Cell cell) {
        return level != null && level.getWorldBorder().isWithinBounds(SiegeData.pos(cell));
    }

    @Override
    public boolean matches(Cell cell, Part part) {
        return level != null && level.getBlockState(SiegeData.pos(cell)) == state(part);
    }

    @Override
    public boolean place(Cell cell, Part part) {
        if (level == null) return false;
        var pos = SiegeData.pos(cell);
        if (!level.getWorldBorder().isWithinBounds(pos)) return false;
        level.setBlock(pos, state(part), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return matches(cell, part);
    }

    static ResourceKey<Block> blockKey(Part part) {
        var name = switch (part) {
            case OBSIDIAN -> "obsidian";
            case NETHER -> "nether_portal";
            case END -> "end_portal";
            case EYE_EAST, EYE_WEST, EYE_SOUTH, EYE_NORTH -> "end_portal_frame";
        };
        return ResourceKey.create(Registries.BLOCK, ResourceLocation.withDefaultNamespace(name));
    }

    private static BlockState state(Part part) {
        var state = BuiltInRegistries.BLOCK.getOrThrow(blockKey(part)).defaultBlockState();
        return switch (part) {
            case OBSIDIAN, END -> state;
            case NETHER -> state.setValue(NetherPortalBlock.AXIS, Direction.Axis.Z);
            case EYE_EAST -> eye(state, Direction.EAST);
            case EYE_WEST -> eye(state, Direction.WEST);
            case EYE_SOUTH -> eye(state, Direction.SOUTH);
            case EYE_NORTH -> eye(state, Direction.NORTH);
        };
    }

    private static BlockState eye(BlockState frame, Direction direction) {
        return frame.setValue(EndPortalFrameBlock.FACING, direction).setValue(EndPortalFrameBlock.HAS_EYE, true);
    }
}
