package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;

final class ObserverItems {
    private static final String CURSOR = "everdeep_observer_cursor";

    static void onToss(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (data.readable()) retainOverflow(event, data, player.getUUID(), player.getPersistentData(),
                () -> event.getEntity().getItem().save(player.registryAccess()));
    }

    static void retainOverflow(ItemTossEvent event, SiegeData data, UUID id, CompoundTag player, Supplier<Tag> dropped) {
        var siege = data.siege();
        // Closing the menu on death can drop crafting inputs when all normal slots are full.
        if (data.losingInventory(id)) {
            event.setCanceled(true);
            return;
        }
        if (siege.view().filter(view -> view.admission(id) == Siege.Admission.OBSERVER).isEmpty()) return;
        hold(player.getCompound(Player.PERSISTED_NBT_TAG), dropped.get());
        event.setCanceled(true);
    }

    static void hold(CompoundTag saved, Tag cursor) {
        var held = items(saved);
        held.add(cursor);
        saved.put(CURSOR, held);
    }

    private static ListTag items(CompoundTag saved) {
        var held = saved.getList(CURSOR, Tag.TAG_COMPOUND);
        if (saved.contains(CURSOR, Tag.TAG_COMPOUND)) held.add(saved.getCompound(CURSOR));
        return held;
    }

    static void discard(CompoundTag saved) {
        saved.remove(CURSOR);
    }

    static void deliver(ServerPlayer player, SiegeData data) {
        deliver(data, player.getPersistentData(), tag -> insert(player, tag));
    }

    static void deliver(SiegeData data, CompoundTag player, UnaryOperator<CompoundTag> insert) {
        var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.contains(CURSOR) && data.canClaimItems(saved)) deliver(saved, insert);
    }

    static CompoundTag insert(ServerPlayer player, CompoundTag tag) {
        return insert(() -> give(player, tag), () -> MiningSpeed.inventoryChanged(player));
    }

    static CompoundTag insert(Supplier<CompoundTag> give, Runnable changed) {
        var remainder = give.get();
        // Rings and bags are unstackable. A pending return only counts once it fits.
        if (remainder == null) changed.run();
        return remainder;
    }

    private static CompoundTag give(ServerPlayer player, CompoundTag tag) {
        if (!player.isAlive() || player.isRemoved() || SiegePause.restricted(player)) return tag;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        var stack = ItemStack.parseOptional(player.registryAccess(), tag);
        if (stack.isEmpty()) return tag;
        var rest = ItemHandlerHelper.insertItemStacked(inventory, stack, false);
        return rest.isEmpty() ? null : (CompoundTag) rest.save(player.registryAccess());
    }

    static void deliver(CompoundTag saved, UnaryOperator<CompoundTag> insert) {
        var held = items(saved);
        var remaining = new ListTag();
        for (var item : held) {
            var rest = insert.apply((CompoundTag) item);
            if (rest != null) remaining.add(rest);
        }
        if (remaining.isEmpty()) saved.remove(CURSOR);
        else saved.put(CURSOR, remaining);
    }
}
