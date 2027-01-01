package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.server.MiningSpeed;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MiningInventoryMixin {
    @Shadow public ServerPlayer player;

    // Include server grants before a drop, without sampling intermediate slots during a move.
    @Inject(method = {"handleContainerClick", "handleContainerClose", "handleSetCreativeModeSlot",
            "handleInteract", "handleUseItemOn", "handleUseItem", "handlePlayerAction", "handlePlaceRecipe", "handleSelectTrade"},
            at = {@At("HEAD"), @At("RETURN")})
    private void everdeep$transferBoundary(CallbackInfo callback) {
        MiningSpeed.inventoryChanged(player);
    }
}
