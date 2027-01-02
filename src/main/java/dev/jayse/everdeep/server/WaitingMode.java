package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

final class WaitingMode {
    private static final String ORIGINAL = "everdeep_before_waiting";

    private final SiegeData data;
    private final Set<UUID> changing = new HashSet<>();

    WaitingMode(SiegeData data) {
        this.data = data;
    }

    void changed(Participant member, CompoundTag persisted) {
        changed(member, persisted, List.of(member));
    }

    void changed(Participant member, CompoundTag persisted, List<Participant> online) {
        if (!data.readable() || data.siege().watchOnly(member.id())) return;
        if (changing.contains(member.id())) {
            // An announcement can restore access after its roster was fixed. It already sends the controls.
            if (data.siege().admit(member)) data.setDirty();
            return;
        }
        // A successful external change supersedes any cancelled attempt to restore the previous mode.
        persisted.remove(ORIGINAL);
        data.siege().permanentAccessChanged(member, online);
        data.preparationAccessChanged(member);
    }

    void login(ServerPlayer player) {
        if (player.server.getForcedGameType() == GameType.SPECTATOR) {
            player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(ORIGINAL);
        }
        apply(player);
    }

    void apply(ServerPlayer player) {
        var saved = player.getPersistentData();
        var persisted = saved.getCompound(Player.PERSISTED_NBT_TAG);
        apply(player.getUUID(), persisted, player.gameMode.getGameModeForPlayer(), player::setGameMode);
        if (persisted.contains(ORIGINAL)) saved.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    void apply(UUID id, CompoundTag persisted, GameType current, Predicate<GameType> change) {
        // setGameMode synchronously reports successful changes before returning.
        if (!changing.add(id)) return;
        try {
            sync(persisted, current, data.siege().watchOnly(id), change);
        } finally {
            changing.remove(id);
        }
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
