package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ArtifactTransfers {
    public static boolean relevant(ItemStack stack) {
        return stack.getItem() instanceof ArtifactItem || stack.getItem() instanceof BagItem;
    }

    private static boolean owned(Inventory inventory, AbstractContainerMenu menu, Slot slot) {
        return slot.container == inventory || menu instanceof BagMenu bag && slot.container == bag.getContainer();
    }

    private static void explain(Player player) {
        if (player instanceof ServerPlayer server) {
            server.displayClientMessage(Component.translatable("everdeep.artifact.duplicate"), true);
        }
    }

    public static boolean canAdd(Inventory inventory, ItemStack stack) {
        return !relevant(stack) || Siege.canCarry(new CarriedArtifacts(inventory), stack, -1);
    }

    public static boolean canReturn(Inventory inventory, ItemStack stack) {
        if (!relevant(stack)) return true;
        int cursor = stack == inventory.player.containerMenu.getCarried() ? inventory.getContainerSize() : -1;
        return Siege.canCarry(new CarriedArtifacts(inventory), stack, cursor);
    }

    public static boolean receive(Player player, ItemStack stack, int replaced) {
        return !relevant(stack) || receive(new CarriedArtifacts(player.getInventory()), stack, replaced, () -> explain(player));
    }

    static <T> boolean receive(Artifacts.Inventory<T> inventory, T stack, int replaced, Runnable refused) {
        if (Siege.canCarry(inventory, stack, replaced)) return true;
        refused.run();
        return false;
    }

    public static void returnInputs(Inventory inventory, List<ItemStack> inputs, Runnable transfer) {
        if (inputs.stream().noneMatch(ArtifactTransfers::relevant)) {
            transfer.run();
        } else if (!returnInputs(new CarriedArtifacts(inventory), inputs, transfer)) {
            explain(inventory.player);
            if (inventory.player instanceof ServerPlayer player) player.containerMenu.sendAllDataToRemote();
        }
    }

    static <T> boolean returnInputs(Artifacts.Inventory<T> inventory, List<T> inputs, Runnable transfer) {
        if (!Siege.canCarry(inventory, Map.of(), inputs)) return false;
        transfer.run();
        return true;
    }

    public static void creativeMove(ServerPlayer player, CreativeMove<ItemStack> move) {
        var menu = player.inventoryMenu;
        if (!player.isCreative() || player.containerMenu != menu) return;
        var items = new CarriedArtifacts(player.getInventory());
        var features = player.level().enabledFeatures();
        boolean valid = move.changes().stream().allMatch(change -> change.after().isItemEnabled(features)
                && (change.after().isEmpty() || change.after().getCount() <= change.after().getMaxStackSize()));
        if (valid && creativeMove(items, move,
                i -> i == CreativeMove.CURSOR ? items.slots() - 1 : menu.getSlot(i).getContainerSlot(),
                ItemStack::matches, (i, stack) -> {
                    if (i == CreativeMove.CURSOR) {
                        menu.setCarried(stack);
                        menu.setRemoteCarried(stack);
                    } else {
                        menu.getSlot(i).setByPlayer(stack);
                        menu.setRemoteSlot(i, stack);
                    }
                })) {
            menu.broadcastChanges();
            return;
        }
        explain(player);
        for (var change : move.changes()) {
            int i = change.slot();
            if (i < InventoryMenu.ARMOR_SLOT_START || i > CreativeMove.CURSOR) continue;
            var actual = i == CreativeMove.CURSOR ? menu.getCarried() : menu.getSlot(i).getItem();
            PacketDistributor.sendToPlayer(player, new CreativePickup<>(i, actual.copy()));
        }
    }

    public static <T> boolean creativeMove(Artifacts.Inventory<T> inventory, CreativeMove<T> move,
                                           IntUnaryOperator slot, BiPredicate<T, T> same, BiConsumer<Integer, T> replace) {
        var updates = new HashMap<Integer, T>();
        for (var change : move.changes()) {
            if (change.slot() < InventoryMenu.ARMOR_SLOT_START || change.slot() > CreativeMove.CURSOR) return false;
            int index = slot.applyAsInt(change.slot());
            if (!same.test(inventory.item(index), change.before()) || updates.put(index, change.after()) != null) return false;
        }
        if (!Siege.canCarry(inventory, updates, List.of())) return false;
        for (var change : move.changes()) replace.accept(change.slot(), change.after());
        return true;
    }

    public static boolean creative(ServerPlayer player, int index, ItemStack stack) {
        if (!relevant(stack)) return true;
        var target = player.inventoryMenu.getSlot(index);
        var inventory = player.getInventory();
        int replaced = target.container == inventory ? target.getContainerSlot() : -1;
        if (receive(player, stack, replaced)) return true;
        PacketDistributor.sendToPlayer(player, new CreativePickup<>(index, target.getItem().copy()));
        return false;
    }

    public static boolean click(ServerPlayer player, AbstractContainerMenu menu, int index, int button, ClickType type) {
        if (index < 0 || index >= menu.slots.size()) return true;
        var slot = menu.getSlot(index);
        var incoming = slot.getItem();
        if (!relevant(incoming)) return true;
        var inventory = player.getInventory();
        if (allows(new CarriedArtifacts(inventory), incoming, owned(inventory, menu, slot), type, button)) return true;
        explain(player);
        // Chest menus don't synchronize the off hand when rolling back a predicted swap.
        if (type == ClickType.SWAP && button == Inventory.SLOT_OFFHAND) {
            player.connection.send(new ClientboundContainerSetSlotPacket(ClientboundContainerSetSlotPacket.PLAYER_INVENTORY,
                    0, button, inventory.getItem(button)));
        }
        return false;
    }

    public static boolean drag(ServerPlayer player, AbstractContainerMenu menu, Set<Slot> slots) {
        if (slots.size() < 2 || !relevant(menu.getCarried())) return true;
        var inventory = player.getInventory();
        long destinations = slots.stream().filter(slot -> owned(inventory, menu, slot)).count();
        if (drag(new CarriedArtifacts(inventory), menu.getCarried(), destinations)) return true;
        explain(player);
        return false;
    }

    static <T> boolean drag(Artifacts.Inventory<T> inventory, T stack, long destinations) {
        // A non-stackable cursor is consumed by the first placement.
        return destinations <= 1 || Siege.canCarry(inventory, stack, -1);
    }

    public static ItemStack quickMove(ServerPlayer player, AbstractContainerMenu menu, int index, Supplier<ItemStack> move) {
        var slot = menu.getSlot(index);
        var incoming = slot.getItem();
        if (!relevant(incoming)) return move.get();
        var inventory = player.getInventory();
        return quickMove(new CarriedArtifacts(inventory), incoming, owned(inventory, menu, slot), move, () -> {
            explain(player);
            return ItemStack.EMPTY;
        });
    }

    static <T> T quickMove(Artifacts.Inventory<T> inventory, T incoming, boolean owned, Supplier<T> move, Supplier<T> refused) {
        return allows(inventory, incoming, owned, ClickType.QUICK_MOVE, 0) ? move.get() : refused.get();
    }

    static <T> boolean allows(Artifacts.Inventory<T> inventory, T incoming, boolean owned, ClickType type, int button) {
        return switch (type) {
            case PICKUP -> owned || Siege.canCarry(inventory, incoming, inventory.slots() - 1);
            case SWAP -> owned || Siege.canCarry(inventory, incoming, button);
            case QUICK_MOVE -> owned || Siege.canCarry(inventory, incoming, -1);
            case CLONE -> Siege.canCarry(inventory, incoming, -1);
            default -> true;
        };
    }
}
