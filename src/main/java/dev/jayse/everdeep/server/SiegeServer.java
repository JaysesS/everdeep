package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
        NeoForge.EVENT_BUS.addListener(SiegeData::onLogin);
        NeoForge.EVENT_BUS.addListener(WaveAttack::keepWaveMobs);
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
        boolean active = server.getPlayerCount() != 0;
        if (data.areaLoaded != active) {
            updateApproaches(server.overworld(), view, active);
            data.areaLoaded = active;
        }
        if (!active) return;
        if (view.stage() == Siege.Stage.PREPARATION) {
            boolean started = siege.advance(1, livingPlayers(server));
            data.setDirty();
            view = siege.view().orElseThrow();
            if (started) server.getPlayerList().getPlayers().forEach(data::showStatus);
            if (view.ticksLeft() % 20 == 0) {
                var message = SiegeMessages.phase(view);
                server.getPlayerList().getPlayers().forEach(player -> player.displayClientMessage(message, true));
            }
        }
        if (view.stage() == Siege.Stage.BATTLE) {
            attack(server.overworld(), data, view);
        }
    }

    private static Set<UUID> livingPlayers(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream()
                .filter(player -> player.isAlive() && !player.isSpectator())
                .map(ServerPlayer::getUUID).collect(Collectors.toSet());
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

    private static void attack(ServerLevel level, SiegeData data, Siege.View battle) {
        if (battle.deployed() < battle.wave().count()
                && data.siege().deploy(group -> WaveAttack.spawn(level, battle, group))) {
            data.setDirty();
        }
        if (level.getGameTime() % 20 == 0) WaveAttack.approach(level, battle);
    }
}
