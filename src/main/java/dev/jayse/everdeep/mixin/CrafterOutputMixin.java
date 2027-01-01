package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.jayse.everdeep.server.ShopProduction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CrafterBlock.class)
abstract class CrafterOutputMixin {
    // Only the recipe result reaches this call, before ejection and before consuming the inputs.
    @Inject(method = "dispenseFrom", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/world/item/ItemStack;onCraftedBySystem(Lnet/minecraft/world/level/Level;)V"))
    private void everdeep$crafted(BlockState state, ServerLevel level, BlockPos pos, CallbackInfo callback,
                                   @Local CrafterBlockEntity crafter, @Local ItemStack output) {
        ShopProduction.craftedByMachine(level, crafter, output);
    }
}
