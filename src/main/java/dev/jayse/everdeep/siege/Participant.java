package dev.jayse.everdeep.siege;

import java.util.UUID;
import java.util.function.Consumer;

public record Participant(UUID id, Siege.Dimension dimension, boolean alive, boolean spectator, boolean awaitingMineReturn,
                          Consumer<Notice> receive, Runnable returnIfNeeded) {
    public Participant(UUID id, Siege.Dimension dimension, boolean alive, boolean spectator, Consumer<Notice> receive) {
        this(id, dimension, alive, spectator, false, receive, () -> {});
    }

    public static Participant online(UUID id, Siege.Dimension dimension, boolean entityAlive,
                                     boolean endCredits, boolean spectator, Runnable returnIfNeeded, Consumer<Notice> receive) {
        return online(id, dimension, entityAlive, endCredits, spectator, false, returnIfNeeded, receive);
    }

    public static Participant online(UUID id, Siege.Dimension dimension, boolean entityAlive, boolean endCredits,
                                     boolean spectator, boolean awaitingMineReturn, Runnable returnIfNeeded,
                                     Consumer<Notice> receive) {
        return new Participant(id, dimension, entityAlive || endCredits, spectator, awaitingMineReturn, receive,
                entityAlive ? returnIfNeeded : () -> {});
    }

    public record Notice(Siege.View view, boolean announcement, boolean paused) {}

    public void send(Siege.View view, boolean announcement) {
        receive.accept(new Notice(view, announcement, false));
    }

    public void paused(Siege.View view) {
        receive.accept(new Notice(view, true, true));
    }
}
