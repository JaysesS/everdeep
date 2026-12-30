package dev.jayse.everdeep.core;

import dev.jayse.everdeep.server.CoreRepairs;
import dev.jayse.everdeep.server.CoreStorage;
import dev.jayse.everdeep.server.SiegeData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;

public final class CoreBlock extends Block {
    public CoreBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown()) CoreStorage.open(serverPlayer, pos);
            else CoreRepairs.open(serverPlayer, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return false;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (!(level instanceof ServerLevel server) || level.dimension() != Level.OVERWORLD || replacement.is(this)) return;
        // Portal generation writes blocks directly, bypassing player and entity destruction hooks.
        var data = SiegeData.get(server.getServer());
        if (data.readable()) {
            data.siege().onBlockReplaced(SiegeData.cell(pos), part ->
                    level.setBlock(SiegeData.pos(part), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        }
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
