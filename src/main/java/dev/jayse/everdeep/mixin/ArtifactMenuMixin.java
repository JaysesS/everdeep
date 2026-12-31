package dev.jayse.everdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.jayse.everdeep.gear.ArtifactTransfers;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class ArtifactMenuMixin {
    @Shadow @Final private Set<Slot> quickcraftSlots;
    @Shadow private int quickcraftType;
    @Shadow protected abstract void resetQuickCraft();

    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void everdeep$checkTransfer(int slot, int button, ClickType type, Player player, CallbackInfo callback) {
        if (type == ClickType.QUICK_MOVE || !(player instanceof ServerPlayer server)) return;
        var menu = (AbstractContainerMenu) (Object) this;
        if (type == ClickType.QUICK_CRAFT) {
            if (quickcraftType == AbstractContainerMenu.QUICKCRAFT_TYPE_CLONE
                    && AbstractContainerMenu.getQuickcraftHeader(button) == AbstractContainerMenu.QUICKCRAFT_HEADER_END
                    && !ArtifactTransfers.drag(server, menu, quickcraftSlots)) {
                resetQuickCraft();
                callback.cancel();
            }
        } else if (!ArtifactTransfers.click(server, menu, slot, button, type)) callback.cancel();
    }

    // Shift-click can produce several results in one action. Recheck before each craft.
    @WrapOperation(method = "doClick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;quickMoveStack(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack everdeep$quickMove(AbstractContainerMenu menu, Player player, int slot,
                                         Operation<ItemStack> move) {
        if (player instanceof ServerPlayer server) {
            return ArtifactTransfers.quickMove(server, menu, slot, () -> move.call(menu, player, slot));
        }
        return move.call(menu, player, slot);
    }
}
