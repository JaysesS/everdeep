package dev.jayse.everdeep.client;

import dev.jayse.everdeep.gear.ArtifactItem;
import dev.jayse.everdeep.gear.BagItem;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

public final class CreativeArtifacts {
    public static void move(Player player, Runnable click) {
        var client = Minecraft.getInstance();
        if (player != client.player || !(client.screen instanceof CreativeModeInventoryScreen)) {
            click.run();
            return;
        }
        var before = player.inventoryMenu.getItems().stream().map(ItemStack::copy).toList();
        click.run();
        releaseMoved(before, player.inventoryMenu.getItems(),
                stack -> stack.getItem() instanceof ArtifactItem || stack.getItem() instanceof BagItem,
                ItemStack::matches, i -> client.gameMode.handleCreativeModeItemAdd(ItemStack.EMPTY, i));
    }

    // Creative sends independent slot replacements in menu order, sometimes destination first.
    static <T> void releaseMoved(List<T> before, List<T> after, Predicate<T> tracked, BiPredicate<T, T> same,
                                 IntConsumer release) {
        for (int i = InventoryMenu.ARMOR_SLOT_START; i < before.size(); i++) {
            var old = before.get(i);
            if (!tracked.test(old) || same.test(old, after.get(i))) continue;
            for (int j = InventoryMenu.ARMOR_SLOT_START; j < after.size(); j++) {
                if (same.test(old, after.get(j)) && !same.test(old, before.get(j))) {
                    release.accept(i);
                    break;
                }
            }
        }
    }
}
