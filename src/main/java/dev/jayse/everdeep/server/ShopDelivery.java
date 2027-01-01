package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

record ShopDelivery(CompoundTag player, Slots slots, Runnable checkpoint) implements Shop.Inventory {
    private static final String RECEIVED = "everdeep_purchases";

    interface Slots {
        boolean fits(Shop.Lot lot);
        void give(Shop.Lot lot);
    }

    static ShopDelivery buying(ServerPlayer player, SiegeData data) {
        return new ShopDelivery(player.getPersistentData(), new ShopInventory(player.getInventory()),
                () -> data.checkpoint(player.server));
    }

    static void recover(ServerPlayer player, SiegeData data) {
        if (player.isRemoved() || !player.isAlive()) return;
        int delivered = recover(data.siege(), SiegePlayers.member(player), player.getPersistentData(),
                new ShopInventory(player.getInventory()));
        if (delivered > 0) {
            player.inventoryMenu.broadcastChanges();
            player.sendSystemMessage(Component.translatable("everdeep.shop.recovered", delivered));
        }
    }

    static int recover(Siege siege, Participant member, CompoundTag player, Slots slots) {
        // Replayed orders are already in the world save.
        var delivery = new ShopDelivery(player, slots, () -> {});
        return siege.deliverPurchases(member, delivery::received, delivery);
    }

    private static String key(Shop.Lot lot) {
        return lot.item() + "/" + lot.count() + "/" + lot.price();
    }

    private long received(Shop.Order order) {
        var receipts = player.getCompound(Player.PERSISTED_NBT_TAG).getCompound(RECEIVED);
        return receipts.getInt("siege") == order.siege() ? receipts.getLong(key(order.lot())) : 0;
    }

    @Override public boolean fits(Shop.Order order) {
        return received(order) == order.paid() - 1 && slots.fits(order.lot());
    }

    @Override public void give(Shop.Order order) {
        // Commit the debit and the order before the inventory can reach the player save.
        checkpoint.run();
        slots.give(order.lot());
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        var receipts = saved.getCompound(RECEIVED);
        if (receipts.getInt("siege") != order.siege()) receipts = new CompoundTag();
        receipts.putInt("siege", order.siege());
        receipts.putLong(key(order.lot()), order.paid());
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
    }

    static void load(Siege siege, CompoundTag world) {
        for (var item : world.getList("purchases", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) item;
            var lot = new Shop.Lot(tag.getString("item"), tag.getInt("count"), tag.getInt("price"));
            siege.restorePurchase(new Shop.Order(tag.getUUID("player"), tag.getInt("siege"),
                    tag.getLong("battle"), lot, tag.getLong("paid")));
        }
    }
}
