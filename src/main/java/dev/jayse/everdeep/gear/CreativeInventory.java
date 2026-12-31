package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.server.SiegePause;
import dev.jayse.everdeep.siege.CreativeTransfer;
import dev.jayse.everdeep.siege.CreativeTransfer.Action;
import dev.jayse.everdeep.siege.CreativeTransfer.Result;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CreativeInventory {
    public interface Connection {
        boolean everdeep$canDrop();
        CreativeTransfer everdeep$transfers();
    }

    public static void apply(ServerPlayer player, CreativeMove<ItemStack> request) {
        var menu = player.inventoryMenu;
        if (!player.isCreative() || player.containerMenu != menu) return;
        var connection = (Connection) player.connection;
        var items = new CarriedArtifacts(player.getInventory());
        boolean locked = SiegePause.restricted(player);
        var move = locked ? request : request.resolve(stack -> resolve(player, stack));
        var result = connection.everdeep$transfers().apply(items, move.number(), move.action(), move.changes(),
                locked || !valid(player, move), ItemStack::matches, (i, stack) -> {
                    if (i == items.slots() - 1) {
                        menu.setCarried(stack);
                        menu.setRemoteCarried(stack);
                    } else {
                        int slot = menu.findSlot(items.inventory(), i).orElseThrow();
                        menu.getSlot(slot).setByPlayer(stack);
                        menu.setRemoteSlot(slot, stack);
                    }
                }, change -> {
                    var removed = change.before().copyWithCount(change.before().getCount() - change.after().getCount());
                    player.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(-1, removed));
                });
        if (result == Result.APPLIED) menu.broadcastChanges();
        if (result == Result.CONFLICT) ArtifactTransfers.explain(player);
        if (result == Result.STALE) player.displayClientMessage(Component.translatable("everdeep.artifact.changed"), true);
        if (result == Result.NO_SPACE) player.displayClientMessage(Component.translatable("everdeep.artifact.no_space"), true);
        for (var change : request.changes()) {
            int i = change.slot();
            if (i < 0 || i >= items.slots()) continue;
            var actual = items.item(i);
            if (result == Result.APPLIED && ItemStack.matches(actual, change.after())) continue;
            int slot = i == items.slots() - 1 ? CreativeMove.CURSOR : menu.findSlot(items.inventory(), i).orElseThrow();
            PacketDistributor.sendToPlayer(player, new CreativePickup<>(slot, actual.copy()));
        }
    }

    private static boolean referencesBlock(CustomData data) {
        return data.contains("x") && data.contains("y") && data.contains("z");
    }

    // Ctrl-pick sends coordinates. Like the vanilla handler, read the contents on the server.
    private static ItemStack resolve(ServerPlayer player, ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.BLOCK_ENTITY_DATA, CustomData.EMPTY);
        if (!referencesBlock(data)) return stack;
        var pos = BlockEntity.getPosFromTag(data.copyTag());
        var level = player.level();
        var block = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        if (block == null) return stack;
        var copy = stack.copy();
        block.saveToItem(copy, level.registryAccess());
        return copy;
    }

    private static boolean valid(ServerPlayer player, CreativeMove<ItemStack> move) {
        var features = player.level().enabledFeatures();
        for (var change : move.changes()) {
            var stack = change.after();
            if (referencesBlock(stack.getOrDefault(DataComponents.BLOCK_ENTITY_DATA, CustomData.EMPTY))) return false;
            if (!stack.isItemEnabled(features) || !stack.isEmpty() && stack.getCount() > stack.getMaxStackSize()) return false;
        }
        if (move.action() != Action.DROP) return true;
        if (move.changes().size() != 1 || !((Connection) player.connection).everdeep$canDrop()) return false;
        var change = move.changes().getFirst();
        return change.after().getCount() < change.before().getCount()
                && (change.after().isEmpty() || ItemStack.isSameItemSameComponents(change.before(), change.after()));
    }
}
