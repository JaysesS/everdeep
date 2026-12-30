package dev.jayse.everdeep.core;

import dev.jayse.everdeep.server.SiegeData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public final class CoreBlock extends Block {
    public CoreBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return false;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean harvest, FluidState fluid) {
        if (!(level instanceof ServerLevel serverLevel)) return false;
        var data = SiegeData.get(serverLevel.getServer());
        if (!data.readable() || !data.siege().canRemoveOrMove(SiegeData.cell(pos))) return false;
        return super.onDestroyedByPlayer(state, level, pos, player, harvest, fluid);
    }
}
