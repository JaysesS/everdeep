package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.Shop;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.RangedWrapper;

final class ShopInventory implements ShopDelivery.Slots {
    private final Inventory inventory;
    private final RangedWrapper main;
    private boolean changed;

    ShopInventory(Inventory inventory) {
        this.inventory = inventory;
        main = new RangedWrapper(new InvWrapper(inventory), 0, inventory.items.size());
    }

    private boolean insert(Shop.Lot lot, boolean simulate) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lot.item()));
        var stack = new ItemStack(item, lot.count());
        return !stack.isEmpty() && ItemHandlerHelper.insertItemStacked(main, stack, simulate).isEmpty();
    }

    boolean changed() { return changed; }

    @Override public boolean consume(Payment payment) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payment.item()));
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(item) && !inventory.removeItem(slot, 1).isEmpty()) {
                changed = true;
                return true;
            }
        }
        return false;
    }

    @Override public boolean fits(Shop.Lot lot) {
        return insert(lot, true);
    }

    @Override public void give(Shop.Lot lot) {
        if (!insert(lot, false)) throw new IllegalStateException("Inventory changed during purchase");
        changed = true;
    }
}
