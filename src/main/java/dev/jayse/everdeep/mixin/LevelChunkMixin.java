package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.jayse.everdeep.server.BaseConstruction;
import dev.jayse.everdeep.server.MiningWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    // Some blocks (notably redstone wire) notify neighbors directly, regardless of update flags.
    @WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onRemove(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
    private boolean everdeep$allowRemoval(BlockState previous, Level level, BlockPos pos, BlockState next, boolean moving) {
        return BaseConstruction.allowRemovalCallback((LevelChunk) (Object) this, pos);
    }

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void everdeep$changed(BlockPos pos, BlockState state, boolean moving, CallbackInfoReturnable<BlockState> result) {
        var chunk = (LevelChunk) (Object) this;
        BaseConstruction.changed(chunk, pos, result.getReturnValue(), state);
        if (result.getReturnValue() != null) MiningWorlds.terrainChanged(chunk, pos);
    }
}
