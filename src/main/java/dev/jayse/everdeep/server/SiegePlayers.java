package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class SiegePlayers {
    public static Siege.Dimension dimension(Level level) {
        if (level.dimension() == Level.OVERWORLD) return Siege.Dimension.OVERWORLD;
        if (level.dimension() == Level.NETHER) return Siege.Dimension.NETHER;
        if (level.dimension() == Level.END) return Siege.Dimension.END;
        if (level.dimension().location().toString().equals("everdeep:mining")) return Siege.Dimension.MINING;
        return Siege.Dimension.OTHER;
    }

    public static List<Participant> online(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream().map(SiegePlayers::member).toList();
    }

    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = SiegeData.get(player.server);
        if (data.readable()) data.siege().onJoin(member(player));
        else unsupported(player);
    }

    public static void unsupported(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable("everdeep.save.unsupported"));
    }

    private static Participant member(ServerPlayer player) {
        return new Participant(player.getUUID(), dimension(player.level()), player.isAlive(), player.isSpectator(),
                new SiegeDisplay(view -> player.displayClientMessage(SiegeMessages.banner(view), true),
                        view -> announce(player, view)));
    }

    private static void announce(ServerPlayer player, Siege.View view) {
        var center = view.center();
        player.sendSystemMessage(Component.translatable("everdeep.core.status",
                center.x(), center.y(), center.z(), view.health()));
        player.sendSystemMessage(SiegeMessages.phase(view));
        for (var group : view.wave().groups()) player.sendSystemMessage(SiegeMessages.group(group));
    }
}
