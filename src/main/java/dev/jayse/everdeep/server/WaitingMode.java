package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

final class WaitingMode {
    private static final String ORIGINAL = "everdeep_before_waiting";

    static void login(ServerPlayer player, Siege siege) {
        if (player.server.getForcedGameType() == GameType.SPECTATOR) {
            player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(ORIGINAL);
        }
        apply(player, siege);
    }

    static void apply(ServerPlayer player, Siege siege) {
        var saved = player.getPersistentData();
        var persisted = saved.getCompound(Player.PERSISTED_NBT_TAG);
        boolean waiting = siege.view().map(view -> view.watchOnly(player.getUUID())).orElse(false);
        sync(persisted, player.gameMode.getGameModeForPlayer(), waiting, player::setGameMode);
        if (persisted.contains(ORIGINAL)) saved.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    static void sync(CompoundTag persisted, GameType current, boolean waiting, Predicate<GameType> change) {
        if (waiting) {
            if (current != GameType.SPECTATOR && change.test(GameType.SPECTATOR)) {
                persisted.putInt(ORIGINAL, current.getId());
            }
        } else if (persisted.contains(ORIGINAL)) {
            // A server-enforced game mode on login takes precedence over the stored one.
            if (current != GameType.SPECTATOR || change.test(GameType.byId(persisted.getInt(ORIGINAL)))) {
                persisted.remove(ORIGINAL);
            }
        }
    }
}
