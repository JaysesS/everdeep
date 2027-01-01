package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.network.RewardPackets.Vote;

// A portal may replace the screen while clicks are still in flight on the same connection.
final class RewardInput {
    private long ballot;
    private int submitted;
    private boolean dismissed;

    void receive(Choice choice) {
        if (choice.open() || choice.options().isEmpty() || choice.ballot() != ballot) {
            clear();
            ballot = choice.ballot();
        }
    }

    Vote submit(Choice choice, int index) {
        var request = choice.vote(index, submitted);
        submitted = request.number();
        return request;
    }

    void dismiss() { dismissed = true; }
    boolean dismissed() { return dismissed; }

    void clear() {
        submitted = 0;
        dismissed = false;
    }
}
