package dev.jayse.everdeep.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.client.CreativeArtifacts;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MultiPlayerGameMode.class)
abstract class CreativeSlotCaptureMixin {
    @WrapMethod(method = "handleCreativeModeItemAdd")
    private void everdeep$deferSlot(ItemStack item, int slot, Operation<Void> send) {
        if (!CreativeArtifacts.defer(slot, () -> send.call(item, slot))) send.call(item, slot);
    }

    @WrapMethod(method = "handleCreativeModeItemDrop")
    private void everdeep$deferDrop(ItemStack item, Operation<Void> send) {
        if (!CreativeArtifacts.defer(-1, () -> send.call(item))) send.call(item);
    }
}
