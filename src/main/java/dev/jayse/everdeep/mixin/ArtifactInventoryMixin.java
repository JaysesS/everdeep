package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.gear.ArtifactTransfers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Inventory.class)
abstract class ArtifactInventoryMixin implements Container {
    @Shadow @Final public Player player;

    // NeoForge's inventory wrappers consult this before giving items to a player.
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return !(player instanceof ServerPlayer) || ArtifactTransfers.canAdd((Inventory) (Object) this, stack);
    }

    @Inject(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void everdeep$checkPickup(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        if (!canPlaceItem(slot, stack)) callback.setReturnValue(false);
    }

    // Vanilla splits the stack before calling add. Preserve it when a temporary crafting slot disappears.
    @Inject(method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V",
            at = @At("HEAD"), cancellable = true)
    private void everdeep$returnToGround(ItemStack stack, boolean sendPacket, CallbackInfo callback) {
        if (player instanceof ServerPlayer && !ArtifactTransfers.canReturn((Inventory) (Object) this, stack)) {
            player.drop(stack, false);
            callback.cancel();
        }
    }
}
