package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.jayse.everdeep.server.TrapDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({CactusBlock.class, CampfireBlock.class, SweetBerryBushBlock.class})
abstract class ContactTrapMixin {
    // The vanilla damage source has no position. Two touching blocks can have different owners.
    @WrapOperation(method = "entityInside", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean everdeep$contact(Entity target, DamageSource source, float amount, Operation<Boolean> hurt,
                                     @Local(argsOnly = true) BlockPos pos) {
        return hurt.call(target, source, TrapDamage.contact(target, pos, amount));
    }
}
