package dev.jayse.everdeep.client;

import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.network.CreativeMove;
import dev.jayse.everdeep.siege.CreativeTransfer.Action;
import dev.jayse.everdeep.siege.CreativeTransfer.Change;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CreativeArtifacts {
    private static long sequence;
    private static boolean predicting;

    public static boolean capture(int slot) {
        // Never echo unchanged personal slots. Auto-pickup may already have filled one on the server.
        return predicting && (slot == -1 || slot >= InventoryMenu.ARMOR_SLOT_START && slot <= InventoryMenu.SHIELD_SLOT);
    }

    static void predict(Runnable action) {
        predicting = true;
        try {
            action.run();
        } finally {
            predicting = false;
        }
    }

    private static List<ItemStack> snapshot(CarriedArtifacts inventory) {
        var items = new ArrayList<ItemStack>(inventory.slots());
        for (int i = 0; i < inventory.slots(); i++) items.add(inventory.item(i).copy());
        return items;
    }

    public static void move(Minecraft client, Action type, Runnable action) {
        if (predicting || client.player == null) {
            action.run();
            return;
        }
        var inventory = new CarriedArtifacts(client.player.getInventory());
        var before = snapshot(inventory);
        predict(action);
        var edits = changes(before, snapshot(inventory), ItemStack::matches);
        if (!edits.isEmpty()) PacketDistributor.sendToServer(new CreativeMove<>(++sequence, type, edits));
    }

    public static void clear(Minecraft client) {
        var inventory = new CarriedArtifacts(client.player.getInventory());
        var edits = clear(snapshot(inventory), ItemStack.EMPTY, ItemStack::matches);
        if (!edits.isEmpty()) PacketDistributor.sendToServer(new CreativeMove<>(++sequence, Action.EDIT, edits));
    }

    static <T> List<Change<T>> clear(List<T> before, T empty, BiPredicate<T, T> same) {
        var slots = before.subList(0, before.size() - 1); // Shift-delete leaves the cursor alone.
        return changes(slots, Collections.nCopies(slots.size(), empty), same);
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
