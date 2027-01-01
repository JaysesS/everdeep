package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.CoreRepair.Expense;
import dev.jayse.everdeep.siege.CoreRepair.Payment;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import java.util.OptionalLong;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

record ShopDelivery(CompoundTag player, Slots slots, Runnable checkpoint) implements Shop.Receipts {
    private static final String RECEIVED = "everdeep_purchases";

    interface Slots {
        boolean fits(Shop.Lot lot);
        void give(Shop.Lot lot);
        boolean consume(Payment payment);
    }

    static ShopDelivery buying(ServerPlayer player, SiegeData data) {
        return new ShopDelivery(player.getPersistentData(), new ShopInventory(player.getInventory()),
                () -> data.checkpoint(player.server));
    }

    static void recover(ServerPlayer player, SiegeData data) {
        if (player.isRemoved() || !player.isAlive()) return;
        var inventory = new ShopInventory(player.getInventory());
        int delivered = recover(data.siege(), SiegePlayers.member(player), player.getPersistentData(), inventory);
        if (inventory.changed()) player.inventoryMenu.broadcastChanges();
        if (delivered > 0) {
            player.sendSystemMessage(Component.translatable("everdeep.shop.recovered", delivered));
        }
    }

    static int recover(Siege siege, Participant member, CompoundTag player, Slots slots) {
        // Replayed orders are already in the world save.
        var delivery = new ShopDelivery(player, slots, () -> {});
        return siege.deliverPurchases(member, delivery);
    }

    private static String key(Shop.Lot lot) {
        return lot.item() + "/" + lot.count() + "/" + lot.price();
    }

    private long count(int siege, String key) {
        var receipts = player.getCompound(Player.PERSISTED_NBT_TAG).getCompound(RECEIVED);
        return receipts.getInt("siege") == siege ? receipts.getLong(key) : 0;
    }

    @Override public long received(Shop.Order order) {
        return count(order.siege(), key(order.lot()));
    }

    @Override public long spent(Expense expense) {
        return count(expense.siege(), expense.payment().item());
    }

    @Override public long spentFromShop(Expense expense) {
        return count(expense.siege(), expense.payment().item() + "/spentFromShop");
    }

    @Override public boolean consume(Payment payment) {
        return slots.consume(payment);
    }

    @Override public boolean fits(Shop.Order order) {
        return received(order) == order.paid() - 1 && slots.fits(order.lot());
    }

    @Override public void give(Shop.Order order) {
        // Commit the debit and the order before the inventory can reach the player save.
        checkpoint.run();
        slots.give(order.lot());
        confirm(order);
    }

    @Override public void confirm(Shop.Order order) {
        record(order.siege(), key(order.lot()), order.paid());
    }

    @Override public void confirm(Expense expense) {
        record(expense.siege(), expense.payment().item(), expense.spent());
    }

    private void record(int siege, String key, long count) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        var receipts = saved.getCompound(RECEIVED);
        if (receipts.getInt("siege") != siege) receipts = new CompoundTag();
        receipts.putInt("siege", siege);
        receipts.putLong(key, count);
        saved.put(RECEIVED, receipts);
        player.put(Player.PERSISTED_NBT_TAG, saved);
    }

    static void save(Siege siege, CompoundTag world) {
        var orders = new ListTag();
        for (var order : siege.purchases()) {
            var tag = new CompoundTag();
            tag.putUUID("player", order.player());
            tag.putInt("siege", order.siege());
            tag.putLong("battle", order.battle());
            tag.putString("item", order.lot().item());
            tag.putInt("count", order.lot().count());
            tag.putInt("price", order.lot().price());
            tag.putLong("paid", order.paid());
            orders.add(tag);
        }
        world.put("purchases", orders);
        var expenses = new ListTag();
        for (var expense : siege.repairExpenses()) {
            var tag = new CompoundTag();
            tag.putUUID("player", expense.player());
            tag.putInt("siege", expense.siege());
            tag.putString("payment", expense.payment().name());
            tag.putLong("spent", expense.spent());
            tag.putLong("received", expense.received());
            expense.shopLimit().ifPresent(limit -> tag.putLong("fromShop", limit));
            expenses.add(tag);
        }
        world.put("repairExpenses", expenses);
    }

    static void load(Siege siege, CompoundTag world) {
        for (var item : world.getList("repairExpenses", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) item;
            siege.restoreRepairExpense(new Expense(tag.getUUID("player"), tag.getInt("siege"),
                    Payment.valueOf(tag.getString("payment")), tag.getLong("spent"),
                    tag.getLong("received"), tag.contains("fromShop")
                            ? OptionalLong.of(tag.getLong("fromShop")) : OptionalLong.empty()));
        }
        for (var item : world.getList("purchases", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) item;
            var lot = new Shop.Lot(tag.getString("item"), tag.getInt("count"), tag.getInt("price"));
            siege.restorePurchase(new Shop.Order(tag.getUUID("player"), tag.getInt("siege"),
                    tag.getLong("battle"), lot, tag.getLong("paid")));
        }
    }
}
