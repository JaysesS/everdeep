package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntFunction;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

public final class BagPickup implements Bag.Pickup<ItemStack> {
    private final CarriedBags bags;
    private final ItemEntity entity;
    private final ItemStack stack;
    private final Function<ItemStack, Boolean> insert;

    private BagPickup(Inventory inventory, ItemEntity entity, ItemStack stack, Function<ItemStack, Boolean> insert) {
        this.bags = new CarriedBags(inventory);
        this.entity = entity;
        this.stack = stack;
        this.insert = insert;
    }

    public static boolean collect(Inventory inventory, ItemEntity entity, ItemStack stack, Function<ItemStack, Boolean> insert) {
        if (entity.isRemoved() || entity.getItem() != stack || stack.isEmpty()) return false;
        var pickup = new BagPickup(inventory, entity, stack, insert);
        var cargo = BagItem.cargo(stack);
        if (inventory.player instanceof ServerPlayer player && player.isCreative()) {
            return creative(pickup.slots(), i -> Slot.read(inventory.getItem(i)),
                    () -> Siege.pickUp(cargo, pickup.bags, pickup),
                    (container, i) -> player.connection.send(new ClientboundContainerSetSlotPacket(
                            container, 0, i, inventory.getItem(i))));
        }
        return Siege.pickUp(cargo, pickup.bags, pickup);
    }

    private record Slot(int count, ItemContainerContents contents) {
        static Slot read(ItemStack stack) {
            return new Slot(stack.getCount(), BagItem.contents(stack));
        }
    }

    // Creative category tabs ignore ordinary updates to the main inventory.
    // Use inventory indices directly, without replacing the item on the cursor.
    static <T> boolean creative(int slots, IntFunction<T> read, BooleanSupplier collect,
                                BiConsumer<Integer, Integer> send) {
        var before = new ArrayList<T>(slots);
        for (int i = 0; i < slots; i++) before.add(read.apply(i));
        if (!collect.getAsBoolean()) return false;
        for (int i = 0; i < slots; i++) {
            if (!before.get(i).equals(read.apply(i))) send.accept(ClientboundContainerSetSlotPacket.PLAYER_INVENTORY, i);
        }
        return true;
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
        if (!inventory.player.hasInfiniteMaterials()) return insert.apply(stack);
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
        if (room >= count()) return insert.apply(stack);
        var portion = stack.copyWithCount(room);
        boolean accepted = insert.apply(portion);
        stack.shrink(room - portion.getCount());
        return accepted;
    }

    @Override
    public void showRemainder() {
        // A new value marks the partial stack for entity synchronization.
        entity.setItem(stack.copy());
    }
}
