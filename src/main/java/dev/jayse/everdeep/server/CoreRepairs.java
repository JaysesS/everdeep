package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.network.RepairPackets;
import dev.jayse.everdeep.network.RepairPackets.Action;
import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Pay;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.CoreRepair.Result;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CoreRepairs {
    private record Request(UUID player, Action action) {}
    record Customer(Predicate<Cell> inReach, ShopDelivery inventory,
                    Consumer<Receipt> received, Consumer<Result> repaired) {}

    private final ArrayDeque<Request> requests = new ArrayDeque<>();
    private final Map<UUID, Runnable> afterClose = new HashMap<>();

    public static void open(ServerPlayer player, BlockPos part) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return;
        }
        var partCell = SiegeData.cell(part);
        data.repairs.open(data, player.getUUID(), () -> {
            if (inReach(player, partCell)) show(player, data.siege(), partCell);
        });
    }

    void open(SiegeData data, UUID id, Runnable show) {
        var offer = data.siege().repairOffer(id);
        if (offer.isEmpty()) show.run();
        else if (requests.stream().anyMatch(request -> request.player.equals(id)
                && request.action instanceof Pay pay && pay.token().equals(offer.get().token()))) {
            afterClose.putIfAbsent(id, show);
        }
    }

    private static void show(ServerPlayer player, Siege siege, Cell part) {
        // Research unlocks the higher combat rate in 13.07.
        var offer = siege.offerRepair(SiegePlayers.member(player), part, UUID.randomUUID(), false);
        if (offer.isEmpty()) {
            message(player, Result.CLOSED);
            return;
        }
        var view = siege.view().orElseThrow();
        PacketDistributor.sendToPlayer(player, RepairPackets.Menu.from(offer.get(), view, RepairPackets.Mode.OPEN));
    }

    static void refresh(ServerPlayer player, Siege.View view) {
        var data = SiegeData.get(player.server);
        var id = player.getUUID();
        data.siege().repairOffer(id).ifPresent(offer -> {
            var menu = RepairPackets.Menu.refresh(offer, view);
            if (menu.mode() == RepairPackets.Mode.CLOSE) data.siege().closeRepair(id);
            PacketDistributor.sendToPlayer(player, menu);
        });
    }

    public static void queue(ServerPlayer player, Action action) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return;
        }
        data.repairs.queue(player.getUUID(), action);
    }

    void queue(UUID player, Action action) {
        if (action instanceof Pay pay && (pay.option() < Pay.CANCEL || pay.option() >= Payment.values().length)) return;
        requests.addLast(new Request(player, action));
    }

    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        data.repairs.cancel(data, player.getUUID());
    }

    void cancel(SiegeData data, UUID id) {
        requests.removeIf(request -> request.player.equals(id));
        afterClose.remove(id);
        data.siege().closeRepair(id);
    }

    private static boolean inReach(ServerPlayer player, Cell part) {
        var pos = SiegeData.pos(part);
        return !player.isRemoved() && !MiningWorlds.awaitingReturn(player)
                && player.level().dimension() == Level.OVERWORLD && player.canInteractWithBlock(pos, 1)
                && player.level().getBlockState(pos).getBlock() instanceof CoreBlock;
    }

    static Receipt buy(SiegeData data, UUID player, Buy request, Predicate<Cell> inReach,
                       Shop.Inventory inventory, List<Participant> online) {
        var siege = data.siege();
        var offer = siege.repairOffer(player).filter(open -> open.token().equals(request.token()));
        var result = Shop.Result.CLOSED;
        if (offer.isPresent()) {
            if (inReach.test(offer.get().part())) {
                result = siege.buy(player, request.token(), request.number(), request.item(), inventory, online);
            } else result = Shop.Result.NO_ACCESS;
            if (result.closesMenu()) siege.closeRepair(player);
            if (result == Shop.Result.BOUGHT) data.setDirty();
        }
        long balance = siege.view().map(view -> view.assets().coins()).orElse(0L);
        return new Receipt(request.token(), request.number(), result, balance);
    }

    // Damage and changes of phase for this tick take precedence over spending.
    void process(MinecraftServer server, SiegeData data) {
        if (requests.isEmpty()) return;
        process(data, SiegePlayers.online(server), id -> {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) return null;
            ShopDelivery.recover(player, data);
            return new Customer(part -> inReach(player, part), ShopDelivery.buying(player, data),
                    receipt -> {
                        if (receipt.result() == Shop.Result.BOUGHT) player.inventoryMenu.broadcastChanges();
                        PacketDistributor.sendToPlayer(player, receipt);
                    }, result -> {
                        if (result != Result.REPAIRED) player.sendSystemMessage(refusal(result, data.siege()));
                    });
        });
    }

    void process(SiegeData data, List<Participant> online, Function<UUID, Customer> resolve) {
        while (!requests.isEmpty()) {
            var request = requests.removeFirst();
            var id = request.player;
            var customer = resolve.apply(id);
            if (customer == null) continue;
            switch (request.action) {
                case Buy buy -> customer.received.accept(buy(data, id, buy, customer.inReach, customer.inventory, online));
                case Pay pay -> pay(data, id, pay, customer, online);
            }
        }
        afterClose.values().forEach(Runnable::run);
        afterClose.clear();
    }

    private static void pay(SiegeData data, UUID id, Pay pay, Customer customer, List<Participant> online) {
        var siege = data.siege();
        var offer = siege.repairOffer(id).filter(open -> open.token().equals(pay.token()));
        if (pay.option() == Pay.CANCEL) {
            if (offer.isPresent()) siege.closeRepair(id);
            return;
        }
        if (offer.isPresent() && !customer.inReach.test(offer.get().part())) {
            siege.closeRepair(id);
            customer.repaired.accept(Result.CLOSED);
            return;
        }
        var payment = Payment.values()[pay.option()];
        var result = siege.repair(id, pay.token(), payment, customer.inventory, online);
        if (result == Result.REPAIRED) {
            data.setDirty();
            if (payment != Payment.COINS) {
                customer.inventory.checkpoint().run();
                customer.inventory.confirm(siege.repairExpense(id, payment));
            }
        }
        customer.repaired.accept(result);
    }

    private static void message(ServerPlayer player, Result result) {
        player.displayClientMessage(message(result), true);
    }

    static Component refusal(Result result, Siege siege) {
        var reply = message(result).copy();
        siege.view().ifPresent(view -> reply.append(" · ").append(Component.translatable("everdeep.repair.status",
                view.health(), view.maxHealth(), view.assets().coins())));
        return reply;
    }

    static Component message(Result result) {
        return Component.translatable("everdeep.repair." + result.name().toLowerCase(Locale.ROOT));
    }
}
