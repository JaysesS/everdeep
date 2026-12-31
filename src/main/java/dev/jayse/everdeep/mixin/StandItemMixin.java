package dev.jayse.everdeep.mixin;

import dev.jayse.everdeep.gear.ArtifactTransfers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ArmorStand.class)
abstract class StandItemMixin {
    @Inject(method = "swapItem", at = @At("HEAD"), cancellable = true)
    private void everdeep$swapHand(Player player, EquipmentSlot slot, ItemStack stack, InteractionHand hand,
                                    CallbackInfoReturnable<Boolean> callback) {
        var held = ((ArmorStand) (Object) this).getItemBySlot(slot);
        int replaced = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : Inventory.SLOT_OFFHAND;
        if (!ArtifactTransfers.receive(player, held, replaced)) callback.setReturnValue(false);
    }
}
