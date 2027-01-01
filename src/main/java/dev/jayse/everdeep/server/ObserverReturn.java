package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

final class ObserverReturn {
    static void watch(ServerPlayer player, SiegeData data) {
        var tag = player.getPersistentData();
        data.recordObserver(player.getUUID(), tag);
        var saved = tag.getCompound(Player.PERSISTED_NBT_TAG);
        var cursor = player.containerMenu.getCarried();
        if (!cursor.isEmpty()) {
            ObserverItems.hold(saved, cursor.save(player.registryAccess()));
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        player.closeContainer();
        data.waitingMode.apply(player);
    }

    static void pending(MinecraftServer server, SiegeData data) {
        var siege = data.siege();
        var view = siege.view().orElse(null);
        if (view == null || siege.paused() || view.defeatPending()) return;
        for (var id : view.revivals().keySet()) {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null && attempt(player, data) && view.stage() != Siege.Stage.RETURNING) {
                data.afterReturn(SiegePlayers.member(player), SiegePlayers.online(server));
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
        data.restoreObserver(id, player.getPersistentData(), player.getHealth(), player::setHealth);
        if (!siege.view().orElseThrow().revivals().containsKey(id)) {
            data.waitingMode.apply(player);
            return true;
        }
        return returnWithItems(data, id, player.getPersistentData(), () -> returnToBase(player, data, before),
                tag -> ObserverItems.insert(player, tag), player.inventoryMenu);
    }

    static boolean returnWithItems(SiegeData data, UUID id, CompoundTag player, BooleanSupplier returnToBase,
                                   UnaryOperator<CompoundTag> insert, InventoryMenu menu) {
        var pending = data.siege().view().orElseThrow().revivals().get(id);
        if (pending == null || !returnToBase.getAsBoolean()) return false;
        data.recordRevival(id, pending, player);
        ObserverItems.deliver(data, player, insert);
        menu.sendAllDataToRemote();
        return true;
    }

    private static boolean returnToBase(ServerPlayer player, SiegeData data, Siege.View before) {
        var world = player.server.overworld();
        if (!data.siege().revive(player.getUUID(), SiegeData.cell(world.getSharedSpawnPos()), point -> SafeTravel.inspect(player, point),
                origin -> SafeTravel.surface(player, world, world.getWorldBorder().clampToBounds(SiegeData.pos(origin))),
                point -> SafeTravel.move(player, point))) return false;
        MiningWorlds.returned(player);
        data.waitingMode.apply(player);
        SiegePlayers.applyHearts(player, player, before);
        resetCondition(player);
        return true;
    }

    static void resetCondition(ServerPlayer player) {
        player.removeAllEffects();
        player.clearFire();
        player.setTicksFrozen(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.setAbsorptionAmount(0);
        resetFood(player.getFoodData());
        player.setHealth(player.getMaxHealth());
    }

    static void resetFood(FoodData food) {
        var defaults = new CompoundTag();
        new FoodData().addAdditionalSaveData(defaults);
        food.readAdditionalSaveData(defaults);
    }
}
