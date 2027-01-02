package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.network.RewardPackets.Choice;
import dev.jayse.everdeep.network.RewardPackets.Vote;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class RewardInputTest {
    private final UUID miner = new UUID(7, 1);
    private final Participant ally = new Participant(new UUID(7, 2), END, true, false, n -> {});
    private final List<Participant> afterPortal = List.of(new Participant(miner, NETHER, true, false, n -> {}), ally);

    private Choice receive(Siege siege, boolean open) {
        var packets = new ArrayList<Choice>();
        RewardPackets.update(miner, siege.battleId(), siege.view().orElseThrow(), open, packets::add);
        return packets.getFirst();
    }

    private boolean deliver(Siege siege, Vote vote) {
        return siege.vote(vote.ballot(), vote.wave(), miner, vote.option(), vote.number(), afterPortal, n -> fail());
    }

    @Test
    void theSecondClickStillCountsAfterAPortalReopensTheChoiceBeforeAcknowledgement() {
        var team = List.of(new Participant(miner, OVERWORLD, true, false, n -> {}), ally);
        var wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(new Cell(0, 68, 0), 1000, wave));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemy = new UUID(8, 1);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var input = new RewardInput();
        var firstScreen = receive(siege, true);
        input.receive(firstScreen);
        var first = input.submit(firstScreen, 0);
        siege.advanceVote(20, afterPortal, n -> fail());
        var nextScreen = receive(siege, false);
        input.receive(nextScreen);
        assertTrue(nextScreen.shouldShow(true, input.dismissed()));
        var second = input.submit(nextScreen, 1);
        assertTrue(deliver(siege, first));
        assertTrue(deliver(siege, second));
        assertFalse(deliver(siege, first));
        assertTrue(siege.vote(1, ally.id(), Bonus.HEART, afterPortal, n -> fail()));
        assertEquals(Map.of(Bonus.HEART, 1), siege.view().orElseThrow().rewards().earned());
    }

    @Test
    void aClickRejectedInSpectatorModeDoesNotBlockLaterPermanentVotes() {
        var core = new Cell(0, 68, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var playing = List.of(ally);
        assertTrue(siege.advance(wave.preparationTicks(), playing));
        assertTrue(siege.defenderDied(ally.id()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(playing));
        assertTrue(siege.returnAfterDefeat(ally.id(), null, core,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));

        var input = new RewardInput();
        var original = RewardPackets.permanent(siege, 1, ally.id(), true);
        input.receive(original);
        var stale = input.submit(original, 1);
        var watching = List.of(new Participant(ally.id(), END, true, true, n -> {}));
        assertFalse(siege.votePermanent(stale.ballot(), stale.wave(), stale.round(), ally.id(),
                stale.option(), stale.number(), watching, n -> fail()));
        siege.advancePermanent(20, watching, n -> fail());
        assertEquals(1200, siege.permanent().ticksLeft());
        siege.advancePermanent(20, playing, n -> fail());
        var update = RewardPackets.permanent(siege, 1, ally.id(), false);
        input.receive(update);
        var valid = input.submit(update, 0);
        assertEquals(2, valid.number());
        assertTrue(siege.votePermanent(valid.ballot(), valid.wave(), valid.round(), ally.id(),
                valid.option(), valid.number(), playing, n -> fail()));
        assertEquals(3, siege.history().researchPoints());
    }

    @Test
    void aTemporaryLossOfAccessDoesNotCancelEscape() {
        var input = new RewardInput();
        var vote = new Vote(5, 1, -1, 0, 1);
        var options = List.of("POINTS", "CROSSBOW_TURRET");
        input.receive(new Choice(vote, 60, options, true));
        input.dismiss();
        input.receive(Choice.closed(5, 1));
        var restored = new Choice(vote, 1, options, false);
        input.receive(restored);
        assertFalse(restored.shouldShow(true, input.dismissed()));
    }

    @Test
    void nextPermanentRewardStartsWithFreshButtonsAndClickNumbers() {
        var input = new RewardInput();
        var first = new Choice(new Vote(4, 21, -1, 0, 1), 60, List.of("POINTS", "CROSSBOW_TURRET"), true, 3);
        input.receive(first);
        input.submit(first, 1);
        input.dismiss();
        var second = new Choice(new Vote(4, 21, -1, 0, 2), 59, List.of("POINTS", "DISCOUNT"), false, 3);
        input.receive(second);
        assertFalse(input.dismissed());
        assertEquals(new Vote(4, 21, 1, 1, 2), input.submit(second, 1));
    }

    @Test
    void dismissalAndSubmittedNumbersEndWithTheBallotOrTheConnection() {
        var input = new RewardInput();
        var options = List.of("CORE", "HEART", "DAMAGE");
        var update = new Choice(new Vote(3, 2, -1, 0), 52, options, false);
        input.receive(update);
        assertEquals(1, input.submit(update, 0).number());
        input.dismiss();
        input.receive(update);
        assertTrue(input.dismissed());
        input.clear();
        input.receive(update);
        assertFalse(input.dismissed());
        assertEquals(1, input.submit(update, 1).number());
        input.receive(Choice.closed(3, 2));
        var next = new Choice(new Vote(4, 3, -1, 0), 60, options, true);
        input.receive(next);
        assertEquals(1, input.submit(next, 0).number());
        input.dismiss();
        var resumed = new Choice(new Vote(4, 3, 2, 5), 46, options, true);
        input.receive(resumed);
        assertFalse(input.dismissed());
        assertEquals(6, input.submit(resumed, 1).number());
    }
}
