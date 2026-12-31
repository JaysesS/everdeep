package dev.jayse.everdeep.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

final class InventoryLoss {
    static void apply(ServerPlayer player, SiegeData data) {
        data.applyInventoryLoss(player.getUUID(), player.getPersistentData(), () -> {
            player.stopUsingItem();
            discard(player.getInventory(), player.inventoryMenu, player.containerMenu,
                    player::closeContainer, ItemStack.EMPTY);
        });
    }

    static void discard(Inventory inventory, InventoryMenu personal, AbstractContainerMenu open,
                        Runnable close, ItemStack empty) {
        if (open != personal) open.setCarried(empty);
        personal.setCarried(empty);
        personal.clearCraftingContent();
        inventory.clearContent();
        if (open != personal) {
            // Closing a workbench returns its inputs. Make room first to avoid dropping them.
            close.run();
            inventory.clearContent();
        }
        inventory.setChanged();
        personal.sendAllDataToRemote();
    }
}
