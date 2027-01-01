package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;

final class DefeatReturn {
    static void pending(MinecraftServer server, SiegeData data) {
        var siege = data.siege();
        for (var id : siege.pendingReturns()) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive() || player.isRemoved() || player.wonGame) continue;
            var world = server.overworld();
            var spawn = world.getSharedSpawnPos();
            if (siege.returnAfterDefeat(id, personal(player), SiegeData.cell(spawn),
                    point -> SafeTravel.inspect(player, point), () -> SafeTravel.surface(player, world, spawn).point(),
                    point -> SafeTravel.move(player, point))) {
                MiningWorlds.returned(player);
                player.clearFire();
                data.recordReturn(id, player.getPersistentData());
                arrived(data, () -> data.waitingMode.apply(player), () -> SiegePlayers.member(player),
                        () -> SiegePlayers.online(server));
                ObserverItems.deliver(player, data);
            }
        }
    }

    static void arrived(SiegeData data, Runnable syncMode, Supplier<Participant> current, Supplier<List<Participant>> online) {
        syncMode.run();
        data.afterReturn(current.get(), online.get());
    }

    private static ReturnPoint personal(ServerPlayer player) {
        if (player.getRespawnPosition() == null) return null;
        var key = player.getRespawnDimension();
        if (key != Level.OVERWORLD && key != Level.NETHER && key != Level.END) return null;
        if (player.server.getLevel(key) == null) return null;
        var respawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
        if (respawn.missingRespawnBlock()) return null;
        return new ReturnPoint(SiegePlayers.dimension(respawn.newLevel()), SiegeData.cell(BlockPos.containing(respawn.pos())));
    }
}
