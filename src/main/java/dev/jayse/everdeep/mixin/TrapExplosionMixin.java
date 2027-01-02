package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.server.TrapDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.class)
abstract class TrapExplosionMixin {
    @WrapOperation(method = "onExplosionHit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onBlockExploded(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Explosion;)V"))
    private void everdeep$chain(BlockState state, Level level, BlockPos pos, Explosion explosion,
                                Operation<Void> detonate) {
        if (level instanceof ServerLevel server && state.is(Blocks.TNT)) {
            TrapDamage.explode(server, pos, explosion, () -> detonate.call(state, level, pos, explosion));
        } else {
            detonate.call(state, level, pos, explosion);
        }
    }
}
