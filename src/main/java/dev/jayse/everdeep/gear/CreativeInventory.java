package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.server.SiegePause;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CreativeInventory {
    public enum Result { APPLIED, LOCKED, STALE, CONFLICT }

    public interface DropLimit {
        boolean everdeep$canDrop();
    }

    public static void apply(ServerPlayer player, CreativeMove<ItemStack> move) {
        var menu = player.inventoryMenu;
        if (!player.isCreative() || player.containerMenu != menu) return;
        var items = new CarriedArtifacts(player.getInventory());
        var result = apply(items, move, SiegePause.restricted(player) || !valid(player, move),
                i -> i == CreativeMove.CURSOR ? items.slots() - 1 : menu.getSlot(i).getContainerSlot(),
                ItemStack::matches, (i, stack) -> {
                    if (i == CreativeMove.CURSOR) {
                        menu.setCarried(stack);
                        menu.setRemoteCarried(stack);
                    } else {
                        menu.getSlot(i).setByPlayer(stack);
                        menu.setRemoteSlot(i, stack);
                    }
                }, change -> {
                    var removed = change.before().copyWithCount(change.before().getCount() - change.after().getCount());
                    player.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(-1, removed));
                });
        if (result == Result.APPLIED) {
            menu.broadcastChanges();
            return;
        }
        if (result == Result.CONFLICT) ArtifactTransfers.explain(player);
        if (result == Result.STALE) player.displayClientMessage(Component.translatable("everdeep.artifact.changed"), true);
        for (var change : move.changes()) {
            int i = change.slot();
            if (i < InventoryMenu.ARMOR_SLOT_START || i > CreativeMove.CURSOR) continue;
            var actual = i == CreativeMove.CURSOR ? menu.getCarried() : menu.getSlot(i).getItem();
            PacketDistributor.sendToPlayer(player, new CreativePickup<>(i, actual.copy()));
        }
    }

    private static boolean valid(ServerPlayer player, CreativeMove<ItemStack> move) {
        var features = player.level().enabledFeatures();
        for (var change : move.changes()) {
            var stack = change.after();
            if (!stack.isItemEnabled(features) || !stack.isEmpty() && stack.getCount() > stack.getMaxStackSize()) return false;
        }
        if (!move.drop()) return true;
        if (move.changes().size() != 1 || !((DropLimit) player.connection).everdeep$canDrop()) return false;
        var change = move.changes().getFirst();
        return change.after().getCount() < change.before().getCount()
                && (change.after().isEmpty() || ItemStack.isSameItemSameComponents(change.before(), change.after()));
    }

    public static <T> Result apply(Artifacts.Inventory<T> inventory, CreativeMove<T> move, boolean locked,
                                   IntUnaryOperator slot, BiPredicate<T, T> same, BiConsumer<Integer, T> replace,
                                   Consumer<CreativeMove.Change<T>> drop) {
        if (locked) return Result.LOCKED;
        var updates = new HashMap<Integer, T>();
        for (var change : move.changes()) {
            if (change.slot() < InventoryMenu.ARMOR_SLOT_START || change.slot() > CreativeMove.CURSOR) return Result.STALE;
            int index = slot.applyAsInt(change.slot());
            if (!same.test(inventory.item(index), change.before()) || updates.put(index, change.after()) != null) {
                return Result.STALE;
            }
        }
        if (!Siege.canCarry(inventory, updates, List.of())) return Result.CONFLICT;
        for (var change : move.changes()) replace.accept(change.slot(), change.after());
        if (move.drop()) drop.accept(move.changes().getFirst());
        return Result.APPLIED;
    }
}
