package dev.jayse.everdeep.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.jayse.everdeep.client.CreativeArtifacts;
import dev.jayse.everdeep.siege.CreativeTransfer.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeMoveMixin {
    @Shadow private Slot destroyItemSlot;
    @Shadow private boolean isCreativeSlot(Slot slot) { throw new AssertionError(); }

    // Installing the creative listener sends old client slots before any player input.
    @WrapMethod(method = "init()V")
    private void everdeep$openCreative(Operation<Void> init) {
        CreativeArtifacts.move(Minecraft.getInstance(), Action.EDIT, () -> init.call());
    }

    @WrapMethod(method = "slotClicked")
    private void everdeep$moveCreative(Slot slot, int index, int button, ClickType type, Operation<Void> click) {
        if (slot != null && slot == destroyItemSlot && type == ClickType.QUICK_MOVE) {
            CreativeArtifacts.clear(Minecraft.getInstance());
            return;
        }
        // Only a copy from the catalog can be dropped without removing it from a personal slot.
        if (type == ClickType.THROW && slot != destroyItemSlot && isCreativeSlot(slot)) {
            click.call(slot, index, button, type);
            return;
        }
        boolean drop = type == ClickType.THROW && (slot == null || slot != destroyItemSlot)
                || index == -999 && type == ClickType.PICKUP;
        CreativeArtifacts.move(Minecraft.getInstance(), drop ? Action.DROP : Action.EDIT,
                () -> click.call(slot, index, button, type));
    }

    @WrapMethod(method = "handleHotbarLoadOrSave")
    private static void everdeep$loadHotbar(Minecraft client, int index, boolean load, boolean save, Operation<Void> action) {
        if (load) CreativeArtifacts.move(client, Action.EDIT, () -> action.call(client, index, load, save));
        else action.call(client, index, load, save);
    }
}
