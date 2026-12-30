package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.network.RepairPackets;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.CoreRepair.Result;
import dev.jayse.everdeep.siege.Siege;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CoreRepairs {
    private final LinkedHashMap<UUID, RepairPackets.Pay> requests = new LinkedHashMap<>();

    public static void open(ServerPlayer player, BlockPos part) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return;
        }
        var siege = data.siege();
        var id = player.getUUID();
        if (data.repairs.requests.containsKey(id) || MiningWorlds.awaitingReturn(player)) return;
        // Research unlocks the higher combat rate in 13.07.
        var offer = siege.offerRepair(SiegePlayers.member(player), SiegeData.cell(part), UUID.randomUUID(), false);
        if (offer.isEmpty()) {
            message(player, Result.CLOSED);
            return;
        }
        var view = siege.view().orElseThrow();
        PacketDistributor.sendToPlayer(player, new RepairPackets.Menu(offer.get().token(),
                view.health(), view.maxHealth(), view.assets().coins(), offer.get().efficiency(), RepairPackets.Mode.OPEN));
    }

    static void refresh(ServerPlayer player, Siege.View view) {
        var data = SiegeData.get(player.server);
        var id = player.getUUID();
        data.siege().repairOffer(id).ifPresent(offer -> {
            var menu = RepairPackets.Menu.refresh(offer, view);
            if (menu.mode() == RepairPackets.Mode.CLOSE) data.repairs.cancel(data, id);
            PacketDistributor.sendToPlayer(player, menu);
        });
    }

    public static void queue(ServerPlayer player, RepairPackets.Pay request) {
        if (request.option() < RepairPackets.Pay.CANCEL || request.option() >= Payment.values().length) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var id = player.getUUID();
        var offer = data.siege().repairOffer(id);
        if (offer.isPresent() && offer.get().token().equals(request.token())) {
            if (request.option() == RepairPackets.Pay.CANCEL) data.repairs.cancel(data, id);
            else data.repairs.requests.putIfAbsent(id, request);
        }
    }

    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        data.repairs.cancel(data, player.getUUID());
    }

    void cancel(SiegeData data, UUID id) {
        requests.remove(id);
        data.siege().closeRepair(id);
    }

    // Damage and changes of phase for this tick take precedence over spending.
    void process(MinecraftServer server, SiegeData data) {
        if (requests.isEmpty()) return;
        var online = SiegePlayers.online(server);
        var siege = data.siege();
        while (!requests.isEmpty()) {
            var entry = requests.pollFirstEntry();
            var id = entry.getKey();
            var player = server.getPlayerList().getPlayer(id);
            var offer = siege.repairOffer(id);
            if (player == null || offer.isEmpty()) continue;
            var pos = SiegeData.pos(offer.get().part());
            if (player.isRemoved() || MiningWorlds.awaitingReturn(player)
                    || player.level().dimension() != Level.OVERWORLD || !player.canInteractWithBlock(pos, 1)
                    || !(player.level().getBlockState(pos).getBlock() instanceof CoreBlock)) {
                siege.closeRepair(id);
                message(player, Result.CLOSED);
                continue;
            }
            var pay = entry.getValue();
            var result = siege.repair(id, pay.token(), Payment.values()[pay.option()],
                    payment -> consume(player, payment), online);
            if (result == Result.REPAIRED) data.setDirty();
            else message(player, result);
        }
    }

    private static boolean consume(ServerPlayer player, Payment payment) {
        var item = switch (payment) {
            case IRON -> Items.IRON_INGOT;
            case GOLD -> Items.GOLD_INGOT;
            case DIAMOND -> Items.DIAMOND;
            case COINS -> throw new IllegalArgumentException("Expected material");
        };
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(item)) return !inventory.removeItem(slot, 1).isEmpty();
        }
        return false;
    }

    private static void message(ServerPlayer player, Result result) {
        player.displayClientMessage(Component.translatable("everdeep.repair." + result.name().toLowerCase(Locale.ROOT)), true);
    }
}
