package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import java.util.function.Consumer;

public record SiegeDisplay(Consumer<Siege.View> actionBar, Consumer<Siege.View> chat)
        implements Consumer<Participant.Notice> {
    @Override
    public void accept(Participant.Notice notice) {
        if (notice.announcement()) chat.accept(notice.view());
        actionBar.accept(notice.view());
    }
}
