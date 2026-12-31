package dev.jayse.everdeep.client;

import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.siege.CreativeTransfer.Action;
import dev.jayse.everdeep.siege.CreativeTransfer.Change;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CreativeArtifacts {
    private static long sequence;
    private static List<Runnable> drops;

    public static boolean defer(int slot, Runnable send) {
        if (drops == null) return false;
        if (slot == -1) {
            drops.add(send);
            return true;
        }
        // Never echo unchanged personal slots. Auto-pickup may already have filled one on the server.
        return slot >= InventoryMenu.ARMOR_SLOT_START && slot <= InventoryMenu.SHIELD_SLOT;
    }

    private static List<ItemStack> snapshot(CarriedArtifacts inventory) {
        var items = new ArrayList<ItemStack>(inventory.slots());
        for (int i = 0; i < inventory.slots(); i++) items.add(inventory.item(i).copy());
        return items;
    }

    public static void move(Minecraft client, Action type, Runnable action) {
        if (drops != null || client.player == null) {
            action.run();
            return;
        }
        var inventory = new CarriedArtifacts(client.player.getInventory());
        var before = snapshot(inventory);
        var pending = new ArrayList<Runnable>();
        drops = pending;
        try {
            action.run();
        } finally {
            drops = null;
        }
        var edits = changes(before, snapshot(inventory), ItemStack::matches);
        if (edits.isEmpty()) {
            // Dropping a copy directly from the catalog has no personal source.
            pending.forEach(Runnable::run);
        } else {
            var move = new CreativeMove<>(++sequence, Action.EDIT, edits);
            PacketDistributor.sendToServer(switch (type) {
                case DROP -> move.dropping();
                case PICK -> move.picking();
                case EDIT -> move;
            });
        }
    }

    static <T> List<Change<T>> changes(List<T> before, List<T> after, BiPredicate<T, T> same) {
        var changes = new ArrayList<Change<T>>();
        for (int i = 0; i < before.size(); i++) {
            T old = before.get(i), now = after.get(i);
            if (!same.test(old, now)) changes.add(new Change<>(i, old, now));
        }
        return changes;
    }
}
