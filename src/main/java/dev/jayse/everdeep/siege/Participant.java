package dev.jayse.everdeep.siege;

import java.util.UUID;
import java.util.function.Consumer;

public record Participant(UUID id, Siege.Dimension dimension, boolean alive, boolean spectator,
                          Consumer<Notice> receive) {
    public record Notice(Siege.View view, boolean announcement) {}

    public void send(Siege.View view, boolean announcement) {
        receive.accept(new Notice(view, announcement));
    }
}
