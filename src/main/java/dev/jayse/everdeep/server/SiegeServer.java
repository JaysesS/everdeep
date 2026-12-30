package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Siege;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class SiegeServer {
    private final TicketController tickets;

    public SiegeServer(IEventBus modBus, String modId) {
        tickets = new TicketController(ResourceLocation.fromNamespaceAndPath(modId, "siege"), (level, helper) ->
                Set.copyOf(helper.getBlockTickets().keySet()).forEach(helper::removeAllTickets));
        modBus.addListener((RegisterTicketControllersEvent event) -> event.register(tickets));
        NeoForge.EVENT_BUS.addListener(SiegePlayers::onLogin);
        NeoForge.EVENT_BUS.addListener(SiegePlayers::onClone);
        NeoForge.EVENT_BUS.addListener(WaveAttack::keepWaveMobs);
        NeoForge.EVENT_BUS.addListener(true, WaveAttack::onDeath);
        NeoForge.EVENT_BUS.addListener(WaveAttack::onDamage);
        NeoForge.EVENT_BUS.addListener(WaveAttack::onConversion);
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!server.tickRateManager().runsNormally()) return;
        var data = SiegeData.get(server);
        if (!data.readable()) return;
        var siege = data.siege();
        var view = siege.view().orElse(null);
        if (view == null) return;
        var online = SiegePlayers.online(server);
        boolean active = siege.activeArea(online).isPresent();
        if (data.areaLoaded != active) {
            updateApproaches(server.overworld(), view, active);
            data.areaLoaded = active;
        }
        if (!active) return;
        if (data.awaitingEnemies()) {
            WaveAttack.loadPreviousBattle(server.overworld(), data, view);
            return;
        }
        if (view.stage() == Siege.Stage.PREPARATION) {
            siege.advance(1, online);
            data.setDirty();
            view = siege.view().orElseThrow();
        }
        if (view.stage() == Siege.Stage.BATTLE) {
            var level = server.overworld();
            deploy(level, data, view);
            if (level.getGameTime() % CoreAttack.INTERVAL == 0) WaveAttack.approach(level, data, online);
            if (siege.finishBattle(online)) data.setDirty();
        } else if (view.stage() == Siege.Stage.REWARD) {
            siege.advanceVote(1, online, server.overworld().random::nextInt);
            data.setDirty();
        }
    }

    private void updateApproaches(ServerLevel level, Siege.View view, boolean active) {
        var owner = SiegeData.pos(view.center());
        var area = view.defenceArea();
        for (int x = area.minChunkX(); x <= area.maxChunkX(); x++) {
            for (int z = area.minChunkZ(); z <= area.maxChunkZ(); z++) {
                tickets.forceChunk(level, owner, x, z, active, true);
            }
        }
    }

    private static void deploy(ServerLevel level, SiegeData data, Siege.View battle) {
        if (battle.deployed() < battle.wave().count()
                && data.siege().deploy(group -> WaveAttack.spawn(level, battle, group))) {
            data.setDirty();
        }
    }
}
