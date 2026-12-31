package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.LavaCooler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

public record LavaCooling(ServerLevel level) implements LavaCooler.World {
    public static LavaCooler apply(ServerPlayer player, InteractionHand hand, ItemStack stack,
                                   BlockHitResult hit, LavaCooler cooler) {
        var data = SiegeData.get(player.server);
        var level = player.serverLevel();
        var pos = hit.getBlockPos();
        if (!data.readable() || SiegePause.restricted(player) || player.isRemoved()
                || player.getItemInHand(hand) != stack || stack.isEmpty() || !player.mayBuild()
                || !player.canInteractWithBlock(pos, 1) || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, hit.getDirection(), stack)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return cooler;
        return data.siege().cool(SiegePlayers.member(player), cooler, SiegeData.cell(pos), new LavaCooling(level));
    }

    @Override
    public LavaCooler.Target target(Cell cell) {
        var state = level.getBlockState(SiegeData.pos(cell));
        if (!state.is(Blocks.LAVA)) return LavaCooler.Target.OTHER;
        return state.getFluidState().isSource() ? LavaCooler.Target.SOURCE : LavaCooler.Target.FLOW;
    }

    @Override
    public boolean replaceWithStone(Cell cell) {
        var pos = SiegeData.pos(cell);
        return level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()) && level.getBlockState(pos).is(Blocks.STONE);
    }
}
