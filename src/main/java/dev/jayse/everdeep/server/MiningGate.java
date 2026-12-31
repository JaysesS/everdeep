package dev.jayse.everdeep.server;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;

public final class MiningGate extends Block {
    static final ResourceKey<Level> WORLD = MiningStorage.WORLD;

    public MiningGate(Properties properties) {
        super(properties);
    }

    static void keepSpawn(PlayerSetSpawnEvent event) {
        if (event.getNewSpawn() != null && !Siege.canSetSpawn(SiegePlayers.dimension(event.getSpawnLevel()))) {
            event.setCanceled(true);
            event.getEntity().displayClientMessage(Component.translatable("everdeep.gate.spawn"), true);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player user, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(user instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive() || MiningWorlds.awaitingReturn(player)) return InteractionResult.FAIL;
        var data = SiegeData.get(player.server);
        if (!data.readable()) {
            SiegePlayers.unsupported(player);
            return InteractionResult.FAIL;
        }
        var source = level.dimension();
        if (source != (this == Everdeep.RETURN_GATE.get() ? WORLD : Level.OVERWORLD)) {
            message(player, Expeditions.Result.CLOSED);
            return InteractionResult.CONSUME;
        }
        var request = new Request(player, source, pos.immutable(), data.siege().expeditions(),
                data.siege().view().map(Siege.View::stage).orElse(null));
        data.gateRequests.put(player.getUUID(), request);
        request.tryMove(data, true);
        return InteractionResult.CONSUME;
    }

    private static void message(ServerPlayer player, Expeditions.Result result) {
        player.displayClientMessage(Component.translatable("everdeep.gate." + result.name().toLowerCase(Locale.ROOT)), true);
    }

    static void pending(MinecraftServer server, SiegeData data) {
        if (data.gateRequests.isEmpty()) return;
        for (var request : List.copyOf(data.gateRequests.values())) {
            var id = request.player.getUUID();
            if (server.getPlayerList().getPlayer(id) != request.player) data.gateRequests.remove(id);
            else request.tryMove(data, false);
        }
    }

    static Cell chooseExit(ServerLevel level) {
        var border = level.getWorldBorder();
        var center = BlockPos.containing(border.getCenterX(), 0, border.getCenterZ());
        var block = Everdeep.RETURN_GATE.get();
        var floor = SafeTravel.platformFloor(level, center, pos -> level.getBlockState(pos).is(block));
        return floor == null ? null : SiegeData.cell(floor.above());
    }

    static Cell prepare(ServerLevel level, Cell gate) {
        if (gate == null) return null;
        var exit = SiegeData.pos(gate);
        var floor = exit.below();
        var block = Everdeep.RETURN_GATE.get();
        for (var pos : BlockPos.betweenClosed(floor.offset(-MiningPortals.WEST, 0, -MiningPortals.DEPTH),
                floor.offset(MiningPortals.EAST, 0, MiningPortals.DEPTH))) {
            if (!level.getWorldBorder().isWithinBounds(pos)) return null;
            if (level.isEmptyBlock(pos) && !level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(),
                    UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return null;
        }
        if (!level.getBlockState(exit).is(block) && !level.setBlock(exit, block.defaultBlockState(), UPDATE_ALL)) {
            return null;
        }
        return gate;
    }

    record Request(ServerPlayer player, ResourceKey<Level> source, BlockPos gate,
                   Expeditions generation, Siege.Stage phase) implements Expeditions.Travel {
        void tryMove(SiegeData data, boolean first) {
            var siege = data.siege();
            var id = player.getUUID();
            var level = player.serverLevel();
            if (player.isRemoved() || !player.isAlive() || player.isSpectator() || level.dimension() != source
                    || !player.canInteractWithBlock(gate, 1) || !(level.getBlockState(gate).getBlock() instanceof MiningGate)
                    || siege.expeditions() != generation || siege.view().map(Siege.View::stage).orElse(null) != phase) {
                data.gateRequests.remove(id);
                message(player, Expeditions.Result.CLOSED);
                return;
            }
            var before = generation.exit();
            var result = siege.useGate(id, SiegePlayers.dimension(level), SiegeData.cell(gate), this);
            if (result == Expeditions.Result.ENTERED) {
                for (var pos : MiningWorlds.entered(player.getPersistentData(), siege, SiegeData.cell(gate))) {
                    player.sendSystemMessage(Component.translatable("everdeep.auto_drill.location", pos.x(), pos.y(), pos.z()));
                }
            }
            if (generation.exit() != before || result == Expeditions.Result.ENTERED || result == Expeditions.Result.RETURNED) {
                data.setDirty();
            }
            if (result != Expeditions.Result.LOADING) data.gateRequests.remove(id);
            if (first || result != Expeditions.Result.LOADING) message(player, result);
        }

        @Override
        public Cell preparePlatform() {
            var level = player.server.getLevel(WORLD);
            if (level == null) return null;
            return prepare(level, chooseExit(level));
        }

        @Override
        public MiningPortals.Site portals() {
            return new PortalSite(player.server.getLevel(WORLD));
        }

        @Override
        public ReturnPoint.Surface surfaceExit(Cell entrance) {
            return SafeTravel.surface(player, player.server.overworld(), SiegeData.pos(entrance));
        }

        @Override
        public ReturnPoint.Landing inspect(ReturnPoint point) {
            return SafeTravel.inspect(player, point);
        }

        @Override
        public boolean move(ReturnPoint target) {
            return SafeTravel.move(player, target);
        }
    }
}
