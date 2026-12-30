package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.network.StoragePackets.Receipt;
import dev.jayse.everdeep.network.StoragePackets.Take;
import dev.jayse.everdeep.network.StoragePackets.Update;
import dev.jayse.everdeep.siege.Siege;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CoreStorage {
    private record Window(UUID token, Map<String, BigInteger> sent) {}
    private final Map<UUID, Window> windows = new HashMap<>();

    public static void open(ServerPlayer player, BlockPos part) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return;
        }
        var id = player.getUUID();
        var siege = data.siege();
        if (data.storage.windows.containsKey(id) || siege.repairOffer(id).isPresent()) return;
        var token = UUID.randomUUID();
        if (MiningWorlds.awaitingReturn(player)
                || !siege.openStorage(SiegePlayers.member(player), SiegeData.cell(part), token)) {
            player.displayClientMessage(Component.translatable("everdeep.storage.closed"), true);
            return;
        }
        data.storage.windows.put(id, new Window(token, null));
        refresh(player, siege.view().orElseThrow());
    }

    static void refresh(ServerPlayer player, Siege.View view) {
        var data = SiegeData.get(player.server);
        var id = player.getUUID();
        var window = data.storage.windows.get(id);
        if (window == null) return;
        if (view.defeatPending() || data.siege().storageAccess(id).isEmpty()
                || view.stage() == Siege.Stage.BATTLE && !view.livingDefender(id)) {
            close(player, data, window.token());
            return;
        }
        var stock = view.assets().stock();
        if (stock == window.sent()) return;
        for (var packet : Update.changes(window.token(), window.sent(), stock)) {
            PacketDistributor.sendToPlayer(player, packet);
        }
        data.storage.windows.put(id, new Window(window.token(), stock));
    }

    public static void take(ServerPlayer player, Take request) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var siege = data.siege();
        var id = player.getUUID();
        var access = siege.storageAccess(id).orElse(null);
        if (access == null || !access.token().equals(request.token())) return;
        if (request.item().isEmpty()) {
            forget(data, id);
            return;
        }
        if (request.number() != access.next()) return;
        var pos = SiegeData.pos(access.part());
        if (player.isRemoved() || player.level().dimension() != Level.OVERWORLD || MiningWorlds.awaitingReturn(player)
                || !player.canInteractWithBlock(pos, 1) || !(player.level().getBlockState(pos).getBlock() instanceof CoreBlock)) {
            close(player, data, access.token());
            return;
        }
        int given = siege.withdraw(id, request.token(), request.number(), request.item(),
                count -> insert(player, request.item(), count), SiegePlayers.online(player.server));
        if (given > 0) data.setDirty();
        PacketDistributor.sendToPlayer(player, new Receipt(access.token(), request.item(), given));
    }

    private static int insert(ServerPlayer player, String id, int count) {
        var key = ResourceLocation.tryParse(id);
        if (key == null) return 0;
        var item = BuiltInRegistries.ITEM.getOptional(key);
        if (item.isEmpty()) return 0;
        var stack = new ItemStack(item.get(), count);
        if (stack.isEmpty()) return 0;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        var remaining = ItemHandlerHelper.insertItemStacked(inventory, stack, false);
        return count - remaining.getCount();
    }

    private static void close(ServerPlayer player, SiegeData data, UUID token) {
        forget(data, player.getUUID());
        PacketDistributor.sendToPlayer(player, new Update(token, false, true, Map.of()));
    }

    static void forget(SiegeData data, UUID id) {
        data.storage.windows.remove(id);
        data.siege().closeStorage(id);
    }

    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (data.readable()) forget(data, player.getUUID());
    }
}
