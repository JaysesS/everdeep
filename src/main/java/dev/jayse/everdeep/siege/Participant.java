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

    public enum Event {
        UPDATE, ANNOUNCEMENT, REWARD_RESULT, PAUSE, ACCESS, BOSS, PERMANENT, PERMANENT_RESULT, DEFEAT_RECAP,
        RESEARCH_OPEN, RESEARCH, RESEARCH_RESULT, RESEARCH_CANCELLED
    }

    public record BossReport(boolean cleared, int defeated, long award, long balance) {}

    public record Notice(Siege.View view, Event event, BossReport boss) {
        public Notice(Siege.View view, Event event) {
            this(view, event, null);
        }

        public boolean rewardResult() { return event == Event.REWARD_RESULT; }
        public boolean research() {
            return event == Event.RESEARCH_OPEN || event == Event.RESEARCH || event == Event.RESEARCH_RESULT
                    || event == Event.RESEARCH_CANCELLED;
        }
        public boolean permanent() { return event == Event.PERMANENT || event == Event.PERMANENT_RESULT; }
        public boolean announcement() {
            return event == Event.ANNOUNCEMENT || event == Event.DEFEAT_RECAP || rewardResult() && !view.awaitingPortal();
        }
        public boolean paused() { return event == Event.PAUSE; }
    }

    public void send(Siege.View view, boolean announcement) {
        receive.accept(new Notice(view, announcement ? Event.ANNOUNCEMENT : Event.UPDATE));
    }

    public void accessChanged(Siege.View view) {
        receive.accept(new Notice(view, Event.ACCESS));
    }

    void rewardResult(Siege.View view) {
        receive.accept(new Notice(view, Event.REWARD_RESULT));
    }

    public void paused(Siege.View view) {
        receive.accept(new Notice(view, Event.PAUSE));
    }
}
