package dev.jayse.everdeep.server;

import dev.jayse.everdeep.core.CoreBlock;
import dev.jayse.everdeep.gear.CarriedArtifacts;
import dev.jayse.everdeep.gear.CreativeInventory;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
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
        NeoForge.EVENT_BUS.addListener(MiningWorlds::onLoad);
        NeoForge.EVENT_BUS.addListener(PortalSite::frameDrops);
        NeoForge.EVENT_BUS.addListener(SiegeWalls::secondaryDrops);
        NeoForge.EVENT_BUS.addListener(MiningGate::keepSpawn);
        NeoForge.EVENT_BUS.addListener(ReadyCommands::register);
        NeoForge.EVENT_BUS.addListener(SiegePause::register);
        NeoForge.EVENT_BUS.addListener(SiegePause::limitCommands);
        NeoForge.EVENT_BUS.addListener(SiegePause::beforeTick);
        NeoForge.EVENT_BUS.addListener(MiningSpeed::beforeTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MiningSpeed::breakSpeed);
        NeoForge.EVENT_BUS.addListener(SiegePlayers::onLogin);
        NeoForge.EVENT_BUS.addListener(SiegePlayers::onLogout);
        NeoForge.EVENT_BUS.addListener(SiegePlayers::onClone);
        NeoForge.EVENT_BUS.addListener(SiegePlayers::onRespawn);
        NeoForge.EVENT_BUS.addListener(CoreRepairs::logout);
        NeoForge.EVENT_BUS.addListener(CoreStorage::logout);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SiegePlayers::onDeath);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SiegePlayers::onPickup);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ShopProduction::mined);
        NeoForge.EVENT_BUS.addListener(ShopProduction::crafted);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ObserverItems::onToss);
        NeoForge.EVENT_BUS.addListener(WaveAttack::trackAttack);
        NeoForge.EVENT_BUS.addListener(WaveAttack::keepWaveMobs);
        NeoForge.EVENT_BUS.addListener(true, WaveAttack::onDeath);
        NeoForge.EVENT_BUS.addListener(WaveAttack::onDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CarriedArtifacts::onDamage);
        NeoForge.EVENT_BUS.addListener(CreativeInventory::closed);
        NeoForge.EVENT_BUS.addListener(WaveAttack::onConversion);
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var data = SiegeData.get(server);
        if (!data.readable()) return;
        if (server.getTickCount() % 100 == 0) data.walls(server.overworld()).refresh(data);
        if (data.siege().paused()) {
            data.repairs.process(server, data);
            data.drills.clear();
            if (data.areaLoaded) {
                updateApproaches(server.overworld(), data.siege().view().orElseThrow(), false);
                data.areaLoaded = false;
            }
            return;
        }
        if (!server.tickRateManager().runsNormally()) return;
        DefeatReturn.pending(server, data);
        ObserverReturn.pending(server, data);
        if (server.getTickCount() % 20 == 0) {
            for (var player : server.getPlayerList().getPlayers()) {
                ObserverItems.deliver(player, data);
                ShopDelivery.recover(player, data);
            }
        }
        MiningWorlds.pending(server, data);
        MiningGate.pending(server, data);
        HandDrilling.tick(server, data);
        advance(server, data);
        data.repairs.process(server, data);
    }

    private void advance(MinecraftServer server, SiegeData data) {
        var siege = data.siege();
        if (siege.view().isEmpty() && siege.research().open()) {
            var previous = siege.research();
            siege.advance(1, SiegePlayers.online(server));
            if (previous != siege.research()) data.setDirty();
        }
        if (siege.permanent().open()) {
            var previous = siege.permanent();
            siege.advancePermanent(1, SiegePlayers.online(server), server.overworld().random::nextInt);
            if (previous != siege.permanent()) data.setDirty();
            return;
        }
        if (siege.view().isEmpty()) return;
        var online = SiegePlayers.online(server);
        var level = server.overworld();
        boolean attackDue = !data.awaitingEnemies() && level.getGameTime() % CoreAttack.INTERVAL == 0;
        Runnable attacks = () -> {
            if (attackDue) WaveAssault.approach(level, data, online);
        };
        boolean justPaused = siege.pauseAfterCombat(online, attacks);
        SiegePause.syncAfterCheck(server, data, justPaused);
        var view = siege.view().orElseThrow();
        boolean active = view.defeatPending() || siege.activeArea(online).isPresent();
        if (data.areaLoaded != active) {
            updateApproaches(server.overworld(), view, active);
            data.areaLoaded = active;
        }
        if (!active) return;
        if (data.awaitingEnemies() && !view.defeatPending()) {
            WaveAttack.loadPreviousBattle(server.overworld(), data, view);
            return;
        }
        AutoDrillBlock.tick(server, data, online);
        view = siege.view().orElseThrow();
        if (view.stage() == Siege.Stage.PREPARATION) {
            if (view.wave().portal() != null && level.getGameTime() % 20 == 0) {
                WaveAttack.showPortal(level, view.center(), view.wave().portal());
            }
            siege.advance(1, online);
            data.setDirty();
            view = siege.view().orElseThrow();
        }
        if (view.stage() == Siege.Stage.BATTLE) {
            long battle = siege.battleId();
            if (!view.defeatPending()) {
                var activeGolem = siege.golem();
                if (data.missing.recover(siege, new WaveRecovery(server, siege))) data.setDirty();
                deploy(level, data, view);
                WeaponFire.tick(level, data);
                attacks.run();
                activeGolem.ifPresent(golem -> GolemPulse.tick(level, data, golem));
            }
            finishBattle(level, data, battle, view, online);
        } else if (view.stage() == Siege.Stage.REWARD) {
            siege.advanceVote(1, online, server.overworld().random::nextInt);
            var latest = siege.view().orElseThrow();
            if (view.awaitingPortal()) {
                if (!latest.awaitingPortal()) data.checkpoint(server);
            } else if (latest.stage() != Siege.Stage.REWARD || latest.awaitingPortal()) {
                data.checkpointRewards(server);
            } else data.setDirty();
        }
    }

    private void finishBattle(ServerLevel level, SiegeData data, long battle, Siege.View view, List<Participant> online) {
        // An interrupted loss can resume before the item entities in the forced chunks have loaded.
        var latest = data.siege().view().orElseThrow();
        boolean baseReady = !latest.defeatPending() || baseLoaded(level, latest);
        var outcome = data.finishBattle(battle, online, part -> {
            var pos = SiegeData.pos(part);
            if (level.getBlockState(pos).getBlock() instanceof CoreBlock) BaseConstruction.remove(level, pos);
        }, (center, assets) -> BaseConstruction.loseBase(level, center, assets), baseReady);
        if (outcome == Siege.Outcome.UNDECIDED) return;
        // Include the single-player host in level.dat and the outcome before the first return.
        level.getServer().saveEverything(true, true, false);
        if (outcome == Siege.Outcome.VICTORY) ObserverReturn.pending(level.getServer(), data);
        if (outcome == Siege.Outcome.DEFEAT) DefeatReturn.pending(level.getServer(), data);
        if (outcome == Siege.Outcome.DEFEAT && data.areaLoaded) {
            updateApproaches(level, view, false);
            data.areaLoaded = false;
        }
    }

    private static boolean baseLoaded(ServerLevel level, Siege.View view) {
        var center = view.center();
        int radius = Siege.BASE_RADIUS;
        for (int x = (center.x() - radius) >> 4; x <= (center.x() + radius) >> 4; x++) {
            for (int z = (center.z() - radius) >> 4; z <= (center.z() + radius) >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null || !chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                        || !level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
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
        if (data.siege().deploy(feet -> WaveAttack.showPortal(level, battle.center(), feet),
                (group, feet) -> WaveAttack.spawn(level, battle, group, feet, data.siege().battleId()))) {
            data.setDirty();
        }
    }
}
