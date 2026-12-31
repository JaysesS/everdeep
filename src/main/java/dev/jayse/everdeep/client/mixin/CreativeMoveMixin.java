package dev.jayse.everdeep.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.client.CreativeArtifacts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeMoveMixin {
    @WrapMethod(method = "slotClicked")
    private void everdeep$moveCreative(Slot slot, int index, int button, ClickType type, Operation<Void> click) {
        boolean drop = type == ClickType.THROW || index == -999 && type == ClickType.PICKUP;
        CreativeArtifacts.move(Minecraft.getInstance(), drop, () -> click.call(slot, index, button, type));
    }

    @WrapMethod(method = "handleHotbarLoadOrSave")
    private static void everdeep$loadHotbar(Minecraft client, int index, boolean load, boolean save, Operation<Void> action) {
        if (load) CreativeArtifacts.move(client, false, () -> action.call(client, index, load, save));
        else action.call(client, index, load, save);
    }
}
