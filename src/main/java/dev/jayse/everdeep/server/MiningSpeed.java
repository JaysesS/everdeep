package dev.jayse.everdeep.server;

import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.gear.HandDrillItem;
import dev.jayse.everdeep.mixin.EquipmentAccess;
import dev.jayse.everdeep.network.MiningSignal;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.MiningRings;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class MiningSpeed {
    private static final class PlayerState {
        int shown;
        long ringSamples;
    }

    private final Map<UUID, PlayerState> players = new HashMap<>();

    private PlayerState state(UUID id) {
        return players.computeIfAbsent(id, ignored -> new PlayerState());
    }

    MiningRings.Bonus update(Siege siege, UUID id, Artifacts worn, int blocks, Consumer<MiningSignal> send) {
        if (blocks > 0) siege.mined(id, worn, blocks);
        var bonus = siege.mining(id, worn);
        int percent = bonus.percent();
        var state = state(id);
        // Two inventory actions can equip and remove a ring between consecutive game mode ticks.
        if (worn.hasMiningRing()) state.ringSamples++;
        if (state.shown == percent) return bonus;
        state.shown = percent;
        send.accept(new MiningSignal(percent));
        return bonus;
    }

    void logout(UUID player) { players.remove(player); }

    PickaxeProgress start(UUID player, float rate, BooleanSupplier reset) {
        var state = state(player);
        long start = state.ringSamples;
        return new PickaxeProgress(rate, state.shown, reset, () -> state.ringSamples != start);
    }

    private static Artifacts worn(ServerPlayer player) {
        return Siege.artifacts(new CarriedArtifacts(player.getInventory()));
    }

    // The overworld ticks once before players and completed drill passes, even before a core exists.
    static void beforeTick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level != level.getServer().overworld()) return;
        var server = level.getServer();
        var data = SiegeData.get(server);
        if (!data.readable()) return;
        if (server.tickRateManager().runsNormally()) data.siege().advanceMining(1);
        for (var player : server.getPlayerList().getPlayers()) sync(data, player, 0);
    }

    public static void inventoryChanged(ServerPlayer player) {
        if (player.connection == null || !player.server.isSameThread()) return;
        var data = SiegeData.get(player.server);
        if (data.readable()) sync(data, player, 0);
    }

    static int percent(ServerPlayer player) {
        return SiegeData.get(player.server).mining.state(player.getUUID()).shown;
    }

    private static MiningRings.Bonus sync(SiegeData data, ServerPlayer player, int blocks) {
        return data.mining.update(data.siege(), player.getUUID(), worn(player), blocks,
                signal -> PacketDistributor.sendToPlayer(player, signal));
    }

    public static boolean refreshTool(ServerPlayer player, PickaxeProgress.Swing current, PickaxeProgress.Swing delayed) {
        boolean pickaxe = player.getMainHandItem().is(ItemTags.PICKAXES);
        if (!pickaxe && current == null && delayed == null) return false;
        if (!SiegeData.get(player.server).readable()) return false;
        return refreshTool(worn(player), pickaxe, current == null ? null : current.progress(),
                delayed == null ? null : delayed.progress(), (EquipmentAccess) player);
    }

    static boolean refreshTool(Artifacts worn, boolean pickaxe, PickaxeProgress current, PickaxeProgress delayed,
                               EquipmentAccess equipment) {
        // Both packet handling and the game mode tick can precede the regular equipment tick.
        boolean wearing = worn.hasMiningRing();
        boolean active = pickaxe && wearing;
        if (current != null) active |= current.trackRing(wearing);
        if (delayed != null) active |= delayed.trackRing(wearing);
        if (active) equipment.everdeep$updateEquipment();
        return wearing;
    }

    public static void harvested(ServerPlayer player, ItemStack tool) {
        // A drill counts the whole square after its last block, even if tagged as a pickaxe.
        if (tool.getItem() instanceof HandDrillItem || !tool.is(ItemTags.PICKAXES)) return;
        mined(player, 1);
    }

    static void mined(ServerPlayer player, int blocks) {
        if (blocks == 0 || player.isCreative() || SiegePause.restricted(player)) return;
        var data = SiegeData.get(player.server);
        if (data.readable()) sync(data, player, blocks);
    }

    static void breakSpeed(PlayerEvent.BreakSpeed event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.server.isSameThread()) return;
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        CarriedArtifacts.accelerate(event, sync(data, player, 0));
    }
}
