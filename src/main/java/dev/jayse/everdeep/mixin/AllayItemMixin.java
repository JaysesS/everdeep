package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.gear.ArtifactTransfers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Allay.class)
abstract class AllayItemMixin {
    // Allay clears its hand before attempting to give the item back.
    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void everdeep$takeItem(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> callback) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return;
        var held = ((Allay) (Object) this).getItemInHand(hand);
        if (!ArtifactTransfers.receive(player, held, -1)) callback.setReturnValue(InteractionResult.FAIL);
    }
}
