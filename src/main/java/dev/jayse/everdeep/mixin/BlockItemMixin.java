package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.jayse.everdeep.server.BaseConstruction;
import dev.jayse.everdeep.siege.Construction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @WrapOperation(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/BlockItem;placeBlock(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean everdeep$before(BlockItem item, BlockPlaceContext context, BlockState state,
                                    Operation<Boolean> place, @Share("placement") LocalRef<Construction.Placement> placement) {
        if (!context.getLevel().isClientSide) {
            placement.set(BaseConstruction.begin(context.getLevel(), context.getClickedPos(), state));
        }
        return place.call(item, context, state);
    }

    @WrapOperation(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;setPlacedBy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)V"))
    private void everdeep$placed(Block block, Level level, BlockPos pos, BlockState state,
                                 LivingEntity placer, ItemStack stack, Operation<Void> place,
                                 @Share("placement") LocalRef<Construction.Placement> placement) {
        place.call(block, level, pos, state, placer, stack);
        if (!level.isClientSide) BaseConstruction.placed(level, pos, placement.get(), placer);
    }
}
