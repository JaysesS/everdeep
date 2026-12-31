package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Bag;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

record CarriedBags(Inventory inventory) implements Bag.Owner<ItemStack> {
    @Override
    public ItemStack item(int slot) {
        return inventory.getItem(slot);
    }

    @Override
    public Bag bag(ItemStack item) {
        var bag = BagItem.read(item);
        return bag != null && bag.canOpen(item.getCount(), BagItem.contents(item).getSlots()) ? bag : null;
    }

    @Override
    public List<ItemStack> contents(ItemStack item) {
        // Preserve gaps and isolate live menu slots from the immutable component.
        return BagItem.contents(item).stream().toList();
    }

    @Override
    public void save(ItemStack item, List<ItemStack> slots) {
        item.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
        inventory.setChanged();
    }
}
