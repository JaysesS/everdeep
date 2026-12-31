package dev.jayse.everdeep.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.client.CreativeArtifacts;
import dev.jayse.everdeep.gear.ArtifactTransfers;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class CreativePickMixin {
    @WrapMethod(method = "pickBlock")
    private void everdeep$pickBlock(Operation<Void> pick) {
        var client = (Minecraft) (Object) this;
        if (client.player != null && client.player.getAbilities().instabuild) {
            CreativeArtifacts.move(client, false, () -> pick.call());
        } else pick.call();
    }

    // Without an empty pocket vanilla would overwrite the selected bag.
    @WrapOperation(method = "pickBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;setPickedItem(Lnet/minecraft/world/item/ItemStack;)V"))
    private void everdeep$keepBag(Inventory inventory, ItemStack stack, Operation<Void> pick) {
        if (inventory.getFreeSlot() == -1 && inventory.findSlotMatchingItem(stack) == -1
                && ArtifactTransfers.relevant(inventory.getItem(inventory.getSuitableHotbarSlot()))) return;
        pick.call(inventory, stack);
    }
}
