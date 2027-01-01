package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.ShopProduction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractFurnaceBlockEntity.class)
abstract class FurnaceOutputMixin {
    // At extraction the output might predate this siege, or a hopper might have collected it.
    @Inject(method = "serverTick", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;setRecipeUsed(Lnet/minecraft/world/item/crafting/RecipeHolder;)V"))
    private static void everdeep$smelted(Level level, BlockPos pos, BlockState state,
                                         AbstractFurnaceBlockEntity furnace, CallbackInfo callback) {
        if (level instanceof ServerLevel world) ShopProduction.smelted(world, furnace.getItem(2));
    }
}
