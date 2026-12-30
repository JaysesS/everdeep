package dev.jayse.everdeep.server;

import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;

final class ObserverItems {
    private static final String CURSOR = "everdeep_observer_cursor";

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
        var saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(CURSOR) || !data.canClaimItems(saved) || !player.isAlive()
                || player.isRemoved() || SiegePause.restricted(player)) return;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        deliver(saved, tag -> {
            var stack = ItemStack.parseOptional(player.registryAccess(), tag);
            if (stack.isEmpty()) return tag;
            var rest = ItemHandlerHelper.insertItemStacked(inventory, stack, false);
            return rest.isEmpty() ? null : (CompoundTag) rest.save(player.registryAccess());
        });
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
