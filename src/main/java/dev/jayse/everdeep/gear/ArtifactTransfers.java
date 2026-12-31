package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ArtifactTransfers {
    private static boolean relevant(ItemStack stack) {
        return stack.getItem() instanceof ArtifactItem || stack.getItem() instanceof BagItem;
    }

    public static boolean canAdd(Inventory inventory, ItemStack stack) {
        if (!relevant(stack)) return true;
        return Siege.canCarry(new CarriedArtifacts(inventory), stack, -1);
    }

    public static boolean canReturn(Inventory inventory, ItemStack stack) {
        if (!relevant(stack)) return true;
        int cursor = stack == inventory.player.containerMenu.getCarried() ? inventory.getContainerSize() : -1;
        return Siege.canCarry(new CarriedArtifacts(inventory), stack, cursor);
    }

    public static boolean creative(ServerPlayer player, int index, ItemStack stack) {
        if (!relevant(stack)) return true;
        var target = player.inventoryMenu.getSlot(index);
        var inventory = player.getInventory();
        int replaced = target.container == inventory ? target.getContainerSlot() : -1;
        if (Siege.canCarry(new CarriedArtifacts(inventory), stack, replaced)) return true;
        PacketDistributor.sendToPlayer(player, new CreativePickup<>(index, target.getItem().copy()));
        player.displayClientMessage(Component.translatable("everdeep.artifact.duplicate"), true);
        return false;
    }

    public static boolean click(ServerPlayer player, AbstractContainerMenu menu, int index, int button, ClickType type) {
        var inventory = player.getInventory();
        if (type == ClickType.QUICK_CRAFT) {
            var stack = menu.getCarried();
            return !relevant(stack) || allows(new CarriedArtifacts(inventory), stack, true, type, button);
        }
        if (index < 0 || index >= menu.slots.size()) return true;
        var slot = menu.getSlot(index);
        var incoming = slot.getItem();
        if (!relevant(incoming)) return true;
        boolean owned = slot.container == inventory || menu instanceof BagMenu bag && slot.container == bag.getContainer();
        if (allows(new CarriedArtifacts(inventory), incoming, owned, type, button)) return true;
        player.displayClientMessage(Component.translatable("everdeep.artifact.duplicate"), true);
        // Chest menus don't synchronize the off hand when rolling back a predicted swap.
        if (type == ClickType.SWAP && button == Inventory.SLOT_OFFHAND) {
            player.connection.send(new ClientboundContainerSetSlotPacket(ClientboundContainerSetSlotPacket.PLAYER_INVENTORY,
                    0, button, inventory.getItem(button)));
        }
        return false;
    }

    static <T> boolean allows(Artifacts.Inventory<T> inventory, T incoming, boolean owned, ClickType type, int button) {
        return switch (type) {
            case PICKUP -> owned || Siege.canCarry(inventory, incoming, inventory.slots() - 1);
            case SWAP -> owned || Siege.canCarry(inventory, incoming, button);
            case QUICK_MOVE -> owned || Siege.canCarry(inventory, incoming, -1);
            case CLONE -> Siege.canCarry(inventory, incoming, -1);
            case QUICK_CRAFT -> AbstractContainerMenu.getQuickcraftType(button) != AbstractContainerMenu.QUICKCRAFT_TYPE_CLONE
                    || Siege.canCarry(inventory, incoming, -1);
            default -> true;
        };
    }
}
