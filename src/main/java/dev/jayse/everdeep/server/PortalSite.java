package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.MiningPortals.Part;
import net.minecraft.core.Direction;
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

    private static BlockState state(Part part) {
        return switch (part) {
            case OBSIDIAN -> Blocks.OBSIDIAN.defaultBlockState();
            case NETHER, END -> switch (part.destination()) {
                case NETHER -> Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z);
                case END -> Blocks.END_PORTAL.defaultBlockState();
                default -> throw new IllegalStateException("Unknown portal destination");
            };
            case EYE_EAST -> eye(Direction.EAST);
            case EYE_WEST -> eye(Direction.WEST);
            case EYE_SOUTH -> eye(Direction.SOUTH);
            case EYE_NORTH -> eye(Direction.NORTH);
        };
    }

    private static BlockState eye(Direction direction) {
        return Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, direction)
                .setValue(EndPortalFrameBlock.HAS_EYE, true);
    }
}
