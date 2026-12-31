package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.gear.ArtifactTransfers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class ArtifactMenuMixin {
    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void everdeep$checkTransfer(int slot, int button, ClickType type, Player player, CallbackInfo callback) {
        if (type == ClickType.QUICK_MOVE || !(player instanceof ServerPlayer server)) return;
        if (!ArtifactTransfers.click(server, (AbstractContainerMenu) (Object) this, slot, button, type)) callback.cancel();
    }

    // Shift-click can produce several results in one action. Recheck before each craft.
    @WrapOperation(method = "doClick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;quickMoveStack(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack everdeep$quickMove(AbstractContainerMenu menu, Player player, int slot,
                                         Operation<ItemStack> move) {
        if (player instanceof ServerPlayer server && !ArtifactTransfers.click(server, menu, slot, 0, ClickType.QUICK_MOVE)) {
            return ItemStack.EMPTY;
        }
        return move.call(menu, player, slot);
    }
}
