package dev.jayse.everdeep.client;

import dev.jayse.everdeep.gear.ArtifactTransfers;
import dev.jayse.everdeep.network.CreativeMove;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CreativeArtifacts {
    // Only on the client thread during one click or hotbar load.
    private static List<Runnable> delayed;

    public static boolean defer(int slot, Runnable send) {
        if (delayed == null || slot != -1 && (slot < InventoryMenu.ARMOR_SLOT_START || slot > InventoryMenu.SHIELD_SLOT)) {
            return false;
        }
        delayed.add(send);
        return true;
    }

    private static List<ItemStack> snapshot(InventoryMenu menu) {
        var items = new ArrayList<ItemStack>(CreativeMove.CURSOR + 1);
        for (var item : menu.getItems()) items.add(item.copy());
        // Even an ordinary cursor item must survive a rejected exchange with a bag.
        items.add(menu.getCarried().copy());
        return items;
    }

    public static void move(Minecraft client, boolean drop, Runnable action) {
        if (delayed != null || client.player == null) {
            action.run();
            return;
        }
        var menu = client.player.inventoryMenu;
        var before = snapshot(menu);
        var packets = new ArrayList<Runnable>();
        delayed = packets;
        try {
            action.run();
        } finally {
            delayed = null;
        }
        var move = changes(before, snapshot(menu), ArtifactTransfers::relevant, ItemStack::matches);
        if (move == null) packets.forEach(Runnable::run);
        else PacketDistributor.sendToServer(drop ? move.dropping() : move);
    }

    static <T> CreativeMove<T> changes(List<T> before, List<T> after, Predicate<T> tracked, BiPredicate<T, T> same) {
        var changes = new ArrayList<CreativeMove.Change<T>>();
        boolean relevant = false;
        for (int i = InventoryMenu.ARMOR_SLOT_START; i < before.size(); i++) {
            T old = before.get(i), now = after.get(i);
            if (same.test(old, now)) continue;
            relevant |= i == CreativeMove.CURSOR || tracked.test(old) || tracked.test(now);
            changes.add(new CreativeMove.Change<>(i, old, now));
        }
        return relevant ? new CreativeMove<>(changes) : null;
    }
}
