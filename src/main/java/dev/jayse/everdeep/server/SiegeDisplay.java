package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

public record SiegeDisplay(Consumer<Siege.View> actionBar, Consumer<Siege.View> chat)
        implements Consumer<Participant.Notice> {
    static boolean recount(SiegeData data, Participant.Notice notice, UUID player,
                           Consumer<Component> chat, Consumer<Component> actionBar) {
        if (!data.awaitingEnemies()) return false;
        var status = SiegePause.phase(data, notice.view(), player);
        if (notice.announcement()) chat.accept(status);
        actionBar.accept(status);
        return true;
    }

    @Override
    public void accept(Participant.Notice notice) {
        if (notice.announcement()) chat.accept(notice.view());
        actionBar.accept(notice.view());
    }
}
