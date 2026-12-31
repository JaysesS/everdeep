package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.gear.ArtifactTransfers;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MerchantMenu.class)
abstract class MerchantPaymentMixin {
    @WrapMethod(method = "tryMoveItems")
    private void everdeep$returnPayment(int offer, Operation<Void> move) {
        var menu = (MerchantMenu) (Object) this;
        if (menu.getSlot(3).container instanceof Inventory inventory) {
            var payment = List.of(menu.getSlot(0).getItem(), menu.getSlot(1).getItem());
            ArtifactTransfers.returnInputs(inventory, payment, () -> {
                if (ArtifactTransfers.roomForPayment(inventory, payment)) move.call(offer);
                else if (inventory.player instanceof ServerPlayer) menu.sendAllDataToRemote();
            });
        } else {
            move.call(offer);
        }
    }
}
