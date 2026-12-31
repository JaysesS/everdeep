package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.Siege;
import java.util.function.Predicate;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class BagPickup implements Bag.Pickup<ItemStack> {
    private final CarriedBags bags;
    private final ItemEntity entity;
    private final ItemStack stack;
    private final Predicate<ItemStack> ordinary;

    private BagPickup(Inventory inventory, ItemEntity entity, ItemStack stack, Predicate<ItemStack> ordinary) {
        this.bags = new CarriedBags(inventory);
        this.entity = entity;
        this.stack = stack;
        this.ordinary = ordinary;
    }

    public static boolean collect(Inventory inventory, ItemEntity entity, ItemStack stack, Predicate<ItemStack> ordinary) {
        if (entity.isRemoved() || entity.getItem() != stack || stack.isEmpty()) return false;
        var pickup = new BagPickup(inventory, entity, stack, ordinary);
        return Siege.pickUp(BagItem.cargo(stack), pickup.bags, pickup);
    }

    @Override
    public int slots() { return bags.inventory().getContainerSize(); }

    @Override
    public int count() { return stack.getCount(); }

    @Override
    public Bag.Session<ItemStack> active() {
        return bags.inventory().player.containerMenu instanceof BagMenu menu ? menu.session() : null;
    }

    @Override
    public void pack(Bag.Session<ItemStack> session) {
        var storage = BagMenu.forPickup(bags.inventory().player, session);
        // SimpleContainer merges compatible stacks, then uses one empty slot.
        while (!stack.isEmpty()) {
            int offered = Math.min(storage.getMaxStackSize(stack), stack.getCount());
            var left = storage.addItem(stack.copyWithCount(offered));
            int accepted = offered - left.getCount();
            if (accepted == 0) break;
            stack.shrink(accepted);
        }
    }

    @Override
    public boolean addToInventory() {
        var inventory = bags.inventory();
        if (!inventory.player.hasInfiniteMaterials()) return ordinary.test(stack);
        // Creative Inventory.add consumes even the part that did not fit.
        int room = 0;
        for (int i = 0; i < slots() && room < count(); i++) {
            if (i >= Inventory.INVENTORY_SIZE && i != Inventory.SLOT_OFFHAND) continue;
            var existing = inventory.getItem(i);
            if (existing.isEmpty() && i != Inventory.SLOT_OFFHAND) room += inventory.getMaxStackSize(stack);
            else if (existing.isStackable() && ItemStack.isSameItemSameComponents(stack, existing)) {
                room += Math.max(0, inventory.getMaxStackSize(existing) - existing.getCount());
            }
        }
        if (room == 0) return false;
        if (room >= count()) return ordinary.test(stack);
        var portion = stack.copyWithCount(room);
        boolean accepted = ordinary.test(portion);
        stack.shrink(room - portion.getCount());
        return accepted;
    }

    @Override
    public void showRemainder() {
        // A new value marks the partial stack for entity synchronization.
        entity.setItem(stack.copy());
    }
}
