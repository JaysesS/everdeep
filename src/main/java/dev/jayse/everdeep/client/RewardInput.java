package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.network.RewardPackets.Vote;

// A portal may replace the screen while clicks are still in flight on the same connection.
final class RewardInput {
    private long ballot;
    private int round;
    private int submitted;
    private boolean dismissed;

    void receive(Choice choice) {
        // A temporary loss of voting rights hides the screen but does not start a new ballot.
        if (choice.open() || choice.ballot() != ballot
                || !choice.options().isEmpty() && choice.round() != round) {
            clear();
            ballot = choice.ballot();
            round = choice.round();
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
