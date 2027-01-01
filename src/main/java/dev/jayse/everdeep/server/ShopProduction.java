package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

public final class ShopProduction {
    static void mined(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player) || !event.getState().is(Tags.Blocks.ORES)) return;
        for (var drop : event.getDrops()) record(player.server, player.getUUID(), drop.getItem());
    }

    static void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && newItem(event.getInventory(), event.getCrafting())) {
            record(player.server, player.getUUID(), event.getCrafting());
        }
    }

    // Combining two worn crossbows repairs an existing item.
    private static boolean newItem(Container inputs, ItemStack result) {
        return !inputs.hasAnyMatching(input -> input.is(result.getItem()));
    }

    public static void craftedByMachine(ServerLevel level, Container inputs, ItemStack result) {
        if (newItem(inputs, result)) record(level.getServer(), null, result);
    }

    public static void smelted(ServerLevel level, ItemStack result) {
        record(level.getServer(), null, result);
    }

    private static void record(MinecraftServer server, UUID player, ItemStack output) {
        if (output.isEmpty()) return;
        var item = BuiltInRegistries.ITEM.getKey(output.getItem()).toString();
        if (Shop.additional(item)) record(SiegeData.get(server), player, item, () -> SiegePlayers.online(server));
    }

    static void record(SiegeData data, UUID player, String item, Supplier<List<Participant>> members) {
        if (!data.readable()) return;
        var siege = data.siege();
        var view = siege.view().orElse(null);
        if (view == null || view.assets().shop().contains(item)) return;
        var online = members.get();
        boolean opened = player == null ? siege.produced(item, online) : siege.producedBy(player, item, online);
        if (opened) data.setDirty();
    }
}
