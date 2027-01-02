package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.jayse.everdeep.server.TrapDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TntBlock.class)
abstract class TrapIgnitionMixin {
    @WrapOperation(method = "onProjectileHit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/TntBlock;onCaughtFire(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/entity/LivingEntity;)V"))
    private void everdeep$ignite(TntBlock block, BlockState state, Level level, BlockPos pos, Direction face,
                                 LivingEntity igniter, Operation<Void> light, @Local(argsOnly = true) Projectile shot) {
        if (level instanceof ServerLevel server) {
            TrapDamage.ignite(server, pos, shot, () -> light.call(block, state, level, pos, face, igniter));
        } else {
            light.call(block, state, level, pos, face, igniter);
        }
    }
}
