package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.BaseConstruction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void everdeep$changed(BlockPos pos, BlockState state, boolean moving, CallbackInfoReturnable<BlockState> result) {
        BaseConstruction.changed((LevelChunk) (Object) this, pos, result.getReturnValue(), state);
    }
}
