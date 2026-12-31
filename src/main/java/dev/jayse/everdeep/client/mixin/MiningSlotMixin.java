package dev.jayse.everdeep.client.mixin;

import dev.jayse.everdeep.client.PickaxeEfficiency;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class MiningSlotMixin {
    @Shadow private void ensureHasSentCarriedItem() { throw new AssertionError(); }

    // Hotbar keys are processed after the usual slot sync and before the first hit.
    @Inject(method = "startDestroyBlock", at = @At("HEAD"))
    private void everdeep$selectBeforeHit(CallbackInfoReturnable<Boolean> result) {
        var player = Minecraft.getInstance().player;
        if (player != null && PickaxeEfficiency.wearingRing(player)) ensureHasSentCarriedItem();
    }
}
