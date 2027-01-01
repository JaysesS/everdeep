package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.server.MiningSpeed;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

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
        if (inventory.player instanceof ServerPlayer player) {
            return collectGear(cargo, () -> giveAndSync(player, () -> Siege.pickUp(cargo, pickup.bags, pickup)),
                    () -> MiningSpeed.inventoryChanged(player));
        }
        return Siege.pickUp(cargo, pickup.bags, pickup);
    }

    static boolean collectGear(Bag.Cargo cargo, BooleanSupplier pickup, Runnable gearChanged) {
        if (!pickup.getAsBoolean()) return false;
        // A carried bag can contain a ring. The next packet may immediately drop either one.
        if (cargo == Bag.Cargo.ARTIFACT || cargo == Bag.Cargo.STORAGE) gearChanged.run();
        return true;
    }

    public static boolean giveAndSync(ServerPlayer player, BooleanSupplier give) {
        if (!player.isCreative()) return give.getAsBoolean();
        return collectAndSyncCreativeSlots(player.inventoryMenu::getItems, ItemStack::copy, ItemStack::matches,
                give, packet -> {
                    PacketDistributor.sendToPlayer(player, packet);
                    // Avoid a second, potentially stale replacement after the player's next click.
                    player.inventoryMenu.setRemoteSlot(packet.slot(), packet.stack());
                });
    }

    // Creative category tabs ignore ordinary updates to the main inventory.
    static <T> boolean collectAndSyncCreativeSlots(Supplier<List<T>> items, UnaryOperator<T> copy,
                                                  BiPredicate<T, T> same, BooleanSupplier collect,
                                                  Consumer<CreativePickup<T>> send) {
        var before = items.get().stream().map(copy).toList();
        if (!collect.getAsBoolean()) return false;
        var after = items.get();
        for (int i = 0; i < after.size(); i++) {
            var stack = after.get(i);
            if (!same.test(before.get(i), stack)) send.accept(new CreativePickup<>(i, copy.apply(stack)));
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
