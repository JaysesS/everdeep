package dev.jayse.everdeep.siege;

import java.util.UUID;
import java.util.function.Consumer;

public record Participant(UUID id, Siege.Dimension dimension, boolean alive, boolean spectator,
                          Consumer<Notice> receive) {
    public static Participant online(UUID id, Siege.Dimension dimension, boolean entityAlive,
                                     boolean endCredits, boolean spectator, Runnable returnToEntry, Consumer<Notice> receive) {
        return new Participant(id, dimension, entityAlive || endCredits, spectator, notice -> {
            if (entityAlive && dimension == Siege.Dimension.MINING && notice.announcement()
                    && !notice.paused() && notice.view().stage() == Siege.Stage.BATTLE) {
                returnToEntry.run();
            }
            receive.accept(notice);
        });
    }

    public record Notice(Siege.View view, boolean announcement, boolean paused) {}

    public void send(Siege.View view, boolean announcement) {
        receive.accept(new Notice(view, announcement, false));
    }

    public void paused(Siege.View view) {
        receive.accept(new Notice(view, true, true));
    }
}
