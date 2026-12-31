package dev.jayse.everdeep.server;

import com.mojang.logging.LogUtils;
import dev.jayse.everdeep.mixin.ServerAccess;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.border.BorderChangeListener;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

import static dev.jayse.everdeep.server.MiningStorage.WORLD;

public final class MiningWorlds {
    private static final String GENERATION = "everdeep_mining_generation";
    private static final String DRILL_NOTICE = "everdeep_drill_notice_generation";
    private static final String ENTRANCE = "everdeep_mining_entrance";
    private static final String RETURN = "everdeep_mining_return";

    // The overworld is loaded before the other dimensions open any of their files.
    static void onLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return;
        var server = world.getServer();
        var data = SiegeData.get(server);
        if (!data.readable()) return;
        if (data.siege().pauseIfNeeded(List.of())) data.setDirty();
        storage(server).everdeep$select(folderOnLoad(data.siege()));
    }

    public static void terrainChanged(LevelChunk chunk, BlockPos pos) {
        if (!(chunk.getLevel() instanceof ServerLevel mine) || mine.dimension() != WORLD) return;
        var server = mine.getServer();
        if (!server.isSameThread() || server.overworld() == null || server.getLevel(WORLD) != mine) return;
        // LevelChunk updates the heightmap before it returns the replaced state.
        int floor = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        if (pos.getY() < floor) return;
        var data = SiegeData.get(server);
        if (data.readable()) data.siege().miningColumnChanged(pos.getX(), pos.getZ(),
                () -> new DrillSite(mine, data).surface(chunk, pos.atY(floor + 1)));
    }

    static long folderOnLoad(Siege siege) {
        // Nobody is online at world creation. Never tick a retired generation after a restart.
        return siege.expeditions().next();
    }

    private static MiningStorage storage(MinecraftServer server) {
        return (MiningStorage) ((ServerAccess) server).everdeep$storage();
    }

    static void entered(CompoundTag saved, long generation, Cell entrance) {
        saved.putLong(GENERATION, generation);
        saved.putLong(ENTRANCE, SiegeData.pos(entrance).asLong());
    }

    static List<Cell> entered(CompoundTag saved, Siege siege, Cell entrance) {
        long generation = siege.expeditions().generation();
        var kept = saved.getCompound(Player.PERSISTED_NBT_TAG);
        long lastVisit = kept.contains(DRILL_NOTICE) ? kept.getLong(DRILL_NOTICE) : saved.getLong(GENERATION);
        kept.putLong(DRILL_NOTICE, generation);
        saved.put(Player.PERSISTED_NBT_TAG, kept);
        entered(saved, generation, entrance);
        return generation != lastVisit ? siege.installedDrills() : List.of();
    }

    static Cell returnOrigin(CompoundTag saved, Cell shared) {
        return saved.contains(ENTRANCE) ? SiegeData.cell(BlockPos.of(saved.getLong(ENTRANCE))) : shared;
    }

    static CompoundTag login(CompoundTag tag, SiegeData data, UUID id, CompoundTag saved) {
        if (!data.readable()) return tag;
        data.reconcileReturn(id, saved);
        boolean inMine = WORLD.location().toString().equals(tag.getString("Dimension"));
        if (!inMine && !saved.getBoolean(RETURN)) return tag;
        var login = data.siege().resumeMine(id, saved.getLong(GENERATION), returnOrigin(saved, null));
        data.setDirty();
        if (!inMine) return tag;
        if (login == Siege.MineLogin.STAY) {
            saved.remove(RETURN);
            return tag;
        }
        saved.putBoolean(RETURN, login == Siege.MineLogin.RETURN_TO_ENTRY);
        var redirected = tag.copy();
        redirected.putString("Dimension", Level.OVERWORLD.location().toString());
        redirected.remove("RootVehicle");
        return redirected;
    }

    // PlayerList.load has already restored the inventory, but has not selected a level yet.
    public static CompoundTag redirect(ServerPlayer player, CompoundTag tag, Vec3 spawn) {
        var data = SiegeData.get(player.server);
        var result = redirect(tag, data, player.getUUID(), player.getPersistentData(), player.getInventory()::clearContent);
        if (result == tag) return tag;
        player.moveTo(spawn, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        return result;
    }

    static CompoundTag redirect(CompoundTag tag, SiegeData data, UUID id, CompoundTag player, Runnable discard) {
        if (!data.readable()) return tag;
        // A saved fall can settle the battle before the first inventory sync.
        data.reconcileRevival(id, player);
        data.applyInventoryLoss(id, player, discard);
        return login(tag, data, id, player);
    }

    static void returned(ServerPlayer player) {
        player.getPersistentData().remove(RETURN);
    }

    static boolean awaitingReturn(ServerPlayer player) {
        return awaitingReturn(player.getPersistentData());
    }

    static boolean awaitingReturn(CompoundTag saved) {
        return saved.getBoolean(RETURN);
    }

    static boolean mustReturn(ServerPlayer player, SiegeData data) {
        return player.isAlive() && (awaitingReturn(player)
                || data.siege().mustLeaveMine(SiegePlayers.dimension(player.level()), true));
    }

    static void returnIfNeeded(ServerPlayer player, SiegeData data) {
        if (player.isRemoved() || player.wonGame || !mustReturn(player, data)) return;
        var world = player.server.overworld();
        returnMiner(player.getPersistentData(), data,
                () -> data.siege().leaveMine(player.getUUID(), SiegeData.cell(world.getSharedSpawnPos()),
                        point -> SafeTravel.inspect(player, point),
                        gate -> SafeTravel.surface(player, world, SiegeData.pos(gate)),
                        point -> SafeTravel.move(player, point)),
                () -> SiegePlayers.member(player));
    }

    static void returnMiner(CompoundTag saved, SiegeData data, BooleanSupplier transfer, Supplier<Participant> arrived) {
        if (!transfer.getAsBoolean()) return;
        saved.remove(RETURN);
        data.setDirty();
        data.siege().view().ifPresent(view -> {
            var member = arrived.get();
            if (view.stage() == Siege.Stage.PREPARATION) data.preparationAccessChanged(member);
            else member.accessChanged(view);
        });
    }

    static void pending(MinecraftServer server, SiegeData data) {
        var siege = data.siege();
        boolean changing = siege.expeditions().changing();
        var mine = server.getLevel(WORLD);
        for (var player : server.getPlayerList().getPlayers()) {
            returnIfNeeded(player, data);
        }
        if (mine == null) return;
        if (!changing) {
            var exit = siege.expeditions().exit();
            if (exit != null && !mine.players().isEmpty() && server.getTickCount() % 20 == 0
                    && mine.getChunkSource().getChunkNow(exit.x() >> 4, exit.z() >> 4) != null) {
                MiningPortals.repair(exit, new PortalSite(mine));
            }
            return;
        }
        var present = new HashSet<UUID>();
        mine.players().forEach(player -> present.add(player.getUUID()));
        var connections = server.getPlayerList().getPlayers().stream().map(Connection::new).toList();
        if (siege.renewMine(present, connections, next -> replace(server, data, mine, next))) {
            // Persist the new terrain and portals before publishing their coordinates.
            server.getLevel(WORLD).save(null, true, false);
            data.checkpoint(server);
            siege.view().filter(view -> view.stage() == Siege.Stage.PREPARATION).ifPresent(view ->
                    SiegePlayers.online(server).stream().filter(siege::canReady).forEach(member -> member.accessChanged(view)));
        }
    }

    private record Connection(ServerPlayer player) implements Expeditions.Connection {
        public Siege.Dimension dimension() { return SiegePlayers.dimension(player.level()); }
        public boolean dead() { return player.isDeadOrDying(); }
        public boolean removed() { return player.isRemoved(); }
        public void bind(Siege.Dimension dimension) {
            player.setServerLevel(SafeTravel.destination(player.server, dimension));
        }
    }

    private static MiningPortals.Platform platform(ServerLevel level, SiegeData data) {
        var planned = data.siege().expeditions().planPlatform(() -> MiningGate.chooseExit(level),
                () -> data.checkpoint(level.getServer()));
        var exit = MiningGate.prepare(level, planned);
        return exit == null ? null : new MiningPortals.Platform(exit, new PortalSite(level), new DrillSite(level, data));
    }

    // Called at the end of the server tick, outside the loop over the level array.
    @SuppressWarnings("deprecation")
    private static MiningPortals.Platform replace(MinecraftServer server, SiegeData data, ServerLevel old, long next) {
        var storage = storage(server);
        if (storage.everdeep$selected() == next) return platform(old, data);
        var chunks = old.getChunkSource();
        chunks.removeTicketsOnClosing();
        if (chunks.chunkMap.hasWork()) {
            chunks.tick(() -> true, false);
            return null;
        }

        var access = (ServerAccess) server;
        var world = server.getWorldData();
        var stem = new LevelStem(old.dimensionTypeRegistration(), chunks.getGenerator());
        old.save(null, true, false);
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(old));
        try {
            old.close();
        } catch (IOException error) {
            LogUtils.getLogger().error("Error closing retired Everdeep mining dimension", error);
        }

        storage.everdeep$select(next);
        var mine = new ServerLevel(server, access.everdeep$executor(), access.everdeep$storage(),
                new DerivedLevelData(world, world.overworldData()), WORLD, stem,
                LoggerChunkProgressListener.createCompleted(), world.isDebugWorld(),
                BiomeManager.obfuscateSeed(world.worldGenOptions().seed()), List.of(), false,
                server.overworld().getRandomSequences());
        var border = server.overworld().getWorldBorder();
        if (data.miningBorder != null) border.removeListener(data.miningBorder);
        mine.getWorldBorder().applySettings(border.createSettings());
        data.miningBorder = new BorderChangeListener.DelegateBorderChangeListener(mine.getWorldBorder());
        border.addListener(data.miningBorder);
        server.forgeGetWorldMap().put(WORLD, mine);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(mine));
        return platform(mine, data);
    }
}
