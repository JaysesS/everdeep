package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;

final class ObserverReturn {
    private static final String CURSOR = "everdeep_observer_cursor";

    static void watch(ServerPlayer player, SiegeData data) {
        var tag = player.getPersistentData();
        data.recordObserver(tag);
        var saved = tag.getCompound(Player.PERSISTED_NBT_TAG);
        saved.remove(CURSOR);
        var cursor = player.containerMenu.getCarried();
        if (!cursor.isEmpty()) {
            saved.put(CURSOR, cursor.save(player.registryAccess()));
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        player.closeContainer();
        WaitingMode.apply(player, data.siege());
    }

    static void pending(MinecraftServer server, SiegeData data) {
        var siege = data.siege();
        var view = siege.view().orElse(null);
        if (view == null || siege.paused() || view.defeatPending()) return;
        for (var id : view.revivals().keySet()) {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null && attempt(player, data) && view.stage() != Siege.Stage.RETURNING) {
                data.onJoin(SiegePlayers.member(player));
            }
        }
        if (view.stage() == Siege.Stage.RETURNING && siege.openVote(SiegePlayers.online(server))) data.setDirty();
    }

    static boolean attempt(ServerPlayer player, SiegeData data) {
        var siege = data.siege();
        var before = siege.view().orElse(null);
        var id = player.getUUID();
        if (before == null || !before.revivals().containsKey(id) || !player.isAlive()
                || player.isRemoved() || player.wonGame) return false;
        // A world saved before victory can be loaded alongside an already returned player.
        data.reconcileRevival(id, player.getPersistentData());
        if (!siege.view().orElseThrow().revivals().containsKey(id)) {
            WaitingMode.apply(player, siege);
            return true;
        }
        if (!siege.revive(id, point -> SafeTravel.inspect(player, point),
                () -> surface(player, SiegeData.pos(before.center())),
                point -> SafeTravel.move(player, point))) return false;
        MiningWorlds.returned(player);
        WaitingMode.apply(player, siege);
        player.removeAllEffects();
        player.clearFire();
        player.setTicksFrozen(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.setAbsorptionAmount(0);
        resetFood(player.getFoodData());
        SiegePlayers.applyHearts(player, player, before);
        player.setHealth(player.getMaxHealth());
        var tag = player.getPersistentData();
        var saved = tag.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.contains(CURSOR)) {
            var cursor = ItemStack.parseOptional(player.registryAccess(), saved.getCompound(CURSOR));
            saved.remove(CURSOR);
            player.inventoryMenu.setCarried(cursor);
        }
        player.inventoryMenu.sendAllDataToRemote();
        data.recordRevival(before.revivals().get(id), tag);
        return true;
    }

    private static ReturnPoint surface(ServerPlayer player, BlockPos center) {
        var level = player.server.overworld();
        var nearest = level.getWorldBorder().clampToBounds(center);
        var landing = SafeTravel.surface(player, level, nearest);
        if (landing.loading() || landing.point() != null) return landing.point();
        return SafeTravel.surface(player, level, level.getSharedSpawnPos()).point();
    }

    static void resetFood(FoodData food) {
        var defaults = new CompoundTag();
        new FoodData().addAdditionalSaveData(defaults);
        food.readAdditionalSaveData(defaults);
    }
}
