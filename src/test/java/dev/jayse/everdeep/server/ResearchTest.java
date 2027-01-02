package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.ResearchPackets.Menu;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Research.Technology.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ResearchTest {
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant.Notice> newcomer = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), MINING, true, false, right::add);
    private final Participant three = new Participant(new UUID(1, 3), END, true, false, newcomer::add);
    private final List<Participant> pair = List.of(one, two);
    private final List<Participant> team = List.of(one, two, three);
    private Siege siege = betweenSieges(1);

    private Siege betweenSieges(int points) {
        var history = new Siege.History(1, 0, 0, 0, Set.of(), points);
        return new Siege(ZOMBIES, null, 2, history, Set.of());
    }

    private void placeCore() {
        var target = new Siege.Target(new Cell(0, 68, 0), new Cell(0, 67, 0));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, pair));
    }

    @Test
    void firstProposalSurvivesPlacementAndNeedsTwoOfThreeToPass() {
        long initial = siege.research().revision();
        assertTrue(siege.propose(initial, one.id(), LONG_SHOT, pair));
        assertFalse(siege.propose(initial, two.id(), FORTIFICATION, pair));
        var vote = siege.research();
        assertEquals(LONG_SHOT, vote.technology());
        assertTrue(vote.votes().isEmpty());
        assertEquals(1200, vote.ticksLeft());
        placeCore();
        assertEquals(vote, siege.research());
        assertTrue(siege.voteResearch(vote.revision(), one.id(), true, 1, pair));
        assertEquals(1, siege.history().researchPoints());
        siege.onJoin(three, team);
        assertTrue(siege.voteResearch(vote.revision(), two.id(), true, 1, team));
        assertEquals(1, siege.history().researchPoints());
        assertTrue(siege.voteResearch(vote.revision(), three.id(), false, 1, team));
        assertEquals(0, siege.history().researchPoints());
        assertEquals(Set.of(LONG_SHOT), siege.research().learned());
        assertFalse(siege.research().open());
        assertFalse(siege.voteResearch(vote.revision(), three.id(), true, 2, team));
        assertFalse(siege.propose(initial, two.id(), FORTIFICATION, team));
        assertFalse(siege.propose(siege.research().revision(), two.id(), FORTIFICATION, team));
        for (var inbox : List.of(left, right, newcomer)) {
            assertEquals(1, inbox.stream().filter(n -> n.event() == Participant.Event.RESEARCH_RESULT).count());
        }
    }

    private long propose(List<Participant> present) {
        assertTrue(siege.propose(siege.research().revision(), two.id(), LONG_SHOT, present));
        return siege.research().revision();
    }

    @Test
    void theSixtiethSecondCountsOnlyStrictMajoritiesAndTheLatestVote() {
        siege = betweenSieges(2);
        long first = propose(pair);
        assertTrue(siege.voteResearch(first, one.id(), true, 1, pair));
        siege.advance(1199, pair);
        assertEquals(1, siege.research().ticksLeft());
        siege.advance(1, pair);
        assertEquals(2, siege.history().researchPoints());
        assertTrue(siege.research().learned().isEmpty());
        assertFalse(siege.research().open());
        assertEquals(left, right);

        long second = propose(team);
        assertFalse(siege.voteResearch(first, two.id(), true, 2, team));
        assertTrue(siege.voteResearch(second, one.id(), true, 1, team));
        siege.advance(1200, team);
        assertEquals(2, siege.history().researchPoints());
        long third = propose(team);
        assertTrue(siege.voteResearch(third, two.id(), false, 1, team));
        assertTrue(siege.voteResearch(third, two.id(), true, 3, team));
        assertFalse(siege.voteResearch(third, two.id(), false, 2, team));
        assertFalse(siege.voteResearch(third, two.id(), false, 3, team));
        assertTrue(siege.voteResearch(third, one.id(), true, 1, team));
        siege.advance(1199, team);
        assertEquals(2, siege.history().researchPoints());
        siege.advance(1, team);
        assertEquals(1, siege.history().researchPoints());
        assertEquals(Set.of(LONG_SHOT), siege.research().learned());
        assertFalse(siege.propose(siege.research().revision(), two.id(), LONG_SHOT, pair));
    }

    @Test
    void firstUnansweredVoteLapsesAndATieEndsImmediately() {
        long revision = propose(pair);
        siege.advance(1200, pair);
        assertFalse(siege.voteResearch(revision, two.id(), true, 1, pair));
        revision = propose(pair);
        assertTrue(siege.voteResearch(revision, two.id(), true, 1, pair));
        assertTrue(siege.voteResearch(revision, one.id(), false, 1, pair));
        assertFalse(siege.research().open());
        assertEquals(1, siege.history().researchPoints());
        assertTrue(siege.research().learned().isEmpty());
    }

    @Test
    void battleStartOverridesAnUnfinishedMajorityEvenAtTheDeadline() {
        placeCore();
        siege.advance(siege.view().orElseThrow().ticksLeft() - 1200, team);
        long vote = propose(team);
        assertTrue(siege.voteResearch(vote, one.id(), true, 1, team));
        assertTrue(siege.voteResearch(vote, two.id(), true, 1, team));
        assertTrue(siege.advance(1200, team));
        assertEquals(1, siege.history().researchPoints());
        assertFalse(siege.research().open());
        assertFalse(siege.voteResearch(vote, three.id(), true, 1, team));
        assertFalse(siege.propose(siege.research().revision(), two.id(), LONG_SHOT, team));
        assertTrue(siege.research().learned().isEmpty());
        for (var inbox : List.of(left, right, newcomer)) {
            assertEquals(1, inbox.stream().filter(n -> n.event() == Participant.Event.RESEARCH_CANCELLED).count());
        }
    }

    @Test
    void earlyReadinessAlsoCancelsResearchButAnEarlierDeadlineIsHonoured() {
        placeCore();
        long revision = propose(pair);
        assertTrue(siege.voteResearch(revision, one.id(), true, 1, pair));
        assertTrue(siege.ready(one.id(), siege.battleId(), true, pair));
        assertTrue(siege.ready(two.id(), siege.battleId(), true, pair));
        assertFalse(siege.research().open());
        assertEquals(1, siege.history().researchPoints());

        siege = betweenSieges(1);
        placeCore();
        revision = propose(team);
        assertTrue(siege.voteResearch(revision, one.id(), true, 1, team));
        assertTrue(siege.voteResearch(revision, two.id(), true, 1, team));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertEquals(0, siege.history().researchPoints());
    }

    private void reload() {
        siege = SiegeData.load(new SiegeData(siege).save(new CompoundTag(), null), ZOMBIES).siege();
    }

    @Test
    void departureSuspendsTheVoteAndRejoiningRestoresTheLastChoice() {
        long revision = propose(team);
        assertTrue(siege.voteResearch(revision, two.id(), true, 1, team));
        siege.advance(1134, team);
        siege.disconnected(two, List.of(one, three));
        assertTrue(siege.voteResearch(revision, one.id(), false, 1, List.of(one, three)));
        assertFalse(siege.voteResearch(revision, two.id(), true, 2, List.of(one, three)));
        siege.disconnected(one, List.of(three));
        var snapshots = new ArrayList<CompoundTag>();
        var data = new SiegeData(siege);
        data.onLogout(three, List.of(), () -> snapshots.add(data.save(new CompoundTag(), null)));
        assertEquals(1, snapshots.size());
        siege = SiegeData.load(snapshots.getFirst(), ZOMBIES).siege();
        siege.advance(10000, List.of());
        assertEquals(66, siege.research().ticksLeft());
        assertEquals(new Research.Vote(true, 1), siege.research().votes().get(two.id()));
        siege.onJoin(two, List.of(two));
        assertEquals(Set.of(LONG_SHOT), siege.research().learned());
        assertEquals(0, siege.history().researchPoints());
        reload();
        assertFalse(siege.voteResearch(revision, two.id(), true, 2, team));
        assertEquals(Set.of(LONG_SHOT), siege.research().learned());
        assertEquals(0, siege.history().researchPoints());
    }

    @Test
    void preparationPausesUntilManualResumeThenRecountsThoseOnline() {
        placeCore();
        long revision = propose(pair);
        assertTrue(siege.voteResearch(revision, one.id(), true, 1, pair));
        siege.advance(21, pair);
        siege.disconnected(one, List.of(two));
        assertTrue(siege.disconnected(two, List.of()));
        reload();
        siege.onJoin(one, List.of(one));
        siege.advance(5000, List.of(one));
        assertEquals(1179, siege.research().ticksLeft());
        assertFalse(siege.voteResearch(revision, one.id(), false, 2, List.of(one)));
        assertTrue(siege.resume(one.id(), siege.battleId(), List.of(one)));
        assertFalse(siege.research().open());
        assertEquals(0, siege.history().researchPoints());
    }

    @Test
    void anOfflineVoteCannotFormAMajorityAndTheLastAbstainerLeavingClosesTheVote() {
        long revision = propose(team);
        assertTrue(siege.voteResearch(revision, three.id(), true, 1, team));
        siege.disconnected(three, pair);
        assertTrue(siege.voteResearch(revision, one.id(), false, 1, pair));
        assertTrue(siege.voteResearch(revision, two.id(), true, 1, pair));
        assertEquals(1, siege.history().researchPoints());
        assertFalse(siege.research().open());
        revision = propose(pair);
        assertTrue(siege.voteResearch(revision, one.id(), true, 1, pair));
        siege.disconnected(two, List.of(one));
        assertEquals(0, siege.history().researchPoints());
    }

    @Test
    void externalSpectatorsCannotProposeOrForceOthersToWait() {
        var spectator = new Participant(three.id(), END, true, true, newcomer::add);
        var present = List.of(one, two, spectator);
        assertFalse(siege.propose(0, three.id(), LONG_SHOT, present));
        long vote = propose(team);
        assertTrue(siege.voteResearch(vote, one.id(), true, 1, team));
        assertTrue(siege.voteResearch(vote, two.id(), true, 1, team));
        new SiegeData(siege).waitingMode.changed(spectator, new CompoundTag(), present);
        assertFalse(siege.research().open());
        assertEquals(0, siege.history().researchPoints());
        assertFalse(siege.voteResearch(vote, three.id(), false, 1, present));
    }

    @Test
    void preResearchWorldKeepsPointsAndPaymentRechecksTheRestoredBalance() {
        var tag = new SiegeData(siege).save(new CompoundTag(), null);
        tag.putInt("format", 27);
        tag.remove("research");
        siege = SiegeData.load(tag, ZOMBIES).siege();
        assertEquals(1, siege.history().researchPoints());
        long revision = propose(pair);
        assertTrue(siege.voteResearch(revision, one.id(), true, 1, pair));
        tag = new SiegeData(siege).save(new CompoundTag(), null);
        tag.putLong("researchPoints", 0);
        siege = SiegeData.load(tag, ZOMBIES).siege();
        assertTrue(siege.voteResearch(revision, two.id(), true, 1, pair));
        assertEquals(0, siege.history().researchPoints());
        assertTrue(siege.research().learned().isEmpty());
        assertFalse(siege.research().open());
    }

    @Test
    void firstLossPaysForOneStudyAndCheckpointsEachChangeBeforeEitherPlayerSeesIt() {
        siege = new Siege(ZOMBIES);
        placeCore();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), pair));
        for (var player : pair) assertTrue(siege.defenderDied(player));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(pair));
        assertEquals(1, siege.history().researchPoints());
        assertTrue(siege.permanent().open());
        var data = new SiegeData(siege);
        var saved = new ArrayList<CompoundTag>();
        var displays = new ArrayList<Menu>();
        var chat = new ArrayList<net.minecraft.network.chat.Component>();
        var display = new SiegeDisplay(c -> fail(), chat::add, c -> fail(), c -> fail(), displays::add);
        var present = pair.stream().map(p -> new Participant(p.id(), p.dimension(), true, true, notice -> {
            data.beforeRewardNotice(notice, () -> saved.add(data.save(new CompoundTag(), null)));
            if (!notice.research()) return;
            var persisted = SiegeData.load(saved.getLast(), ZOMBIES).siege();
            assertEquals(siege.history(), persisted.history());
            assertEquals(siege.research(), persisted.research());
            display.deliver(data, notice, () -> p, () -> fail(), () -> fail(), () -> fail());
        })).toList();
        long revision = propose(present);
        assertEquals(1, saved.size());
        assertTrue(siege.voteResearch(revision, two.id(), true, 1, present));
        assertEquals(2, saved.size());
        assertTrue(siege.voteResearch(revision, one.id(), true, 1, present));
        assertEquals(3, saved.size());
        assertEquals(6, displays.size());
        assertEquals(4, chat.size());
        assertEquals(chat.getFirst(), chat.get(1));
        assertEquals(chat.get(2), chat.getLast());
        assertEquals(displays.getFirst(), displays.get(1));
        assertEquals(0, displays.get(2).ballot().answer());
        assertEquals(1, displays.get(3).ballot().answer());
        assertEquals(0, displays.get(4).points());
        assertEquals(List.of(LONG_SHOT.name()), displays.get(4).learned());
        assertEquals(displays.get(4), displays.getLast());
        assertTrue(siege.permanent().open());
        siege.advancePermanent(1200, present, n -> 0);
        reload();
        assertEquals(2, siege.history().researchPoints());
        assertEquals(Set.of(LONG_SHOT), siege.research().learned());
        assertFalse(siege.voteResearch(revision, one.id(), true, 2, present));
    }

    @Test
    void losingTheOnlyUnreadyPlayerOnTheLastTickStartsBattleBeforeChargingForResearch() {
        placeCore();
        long revision = propose(team);
        for (var player : pair) {
            assertTrue(siege.voteResearch(revision, player.id(), true, 1, team));
            assertTrue(siege.ready(player.id(), siege.battleId(), true, team));
        }
        assertFalse(siege.advance(1199, team));
        assertEquals(1, siege.research().ticksLeft());
        var dead = new Participant(three.id(), END, false, false, newcomer::add);
        assertTrue(siege.advance(1, List.of(one, two, dead)));
        assertCancelledAtStart();
    }

    @Test
    void leavingThreeReadyPlayersStartsBattleEvenIfTwoOfThemSupportedTheProposal() {
        placeCore();
        var fourth = new Participant(new UUID(1, 4), OVERWORLD, true, false, n -> {});
        var four = List.of(one, two, three, fourth);
        long revision = propose(four);
        for (var player : team) assertTrue(siege.ready(player.id(), siege.battleId(), true, four));
        for (var player : pair) assertTrue(siege.voteResearch(revision, player.id(), true, 1, four));
        assertFalse(siege.advance(1199, four));
        assertFalse(siege.disconnected(fourth, team));
        assertTrue(siege.research().open());
        assertTrue(siege.advance(1, team));
        assertCancelledAtStart();
    }

    private void assertCancelledAtStart() {
        assertEquals(Siege.Stage.BATTLE, siege.view().orElseThrow().stage());
        assertEquals(1, siege.history().researchPoints());
        assertTrue(siege.research().learned().isEmpty());
        assertFalse(siege.research().open());
        for (var inbox : List.of(left, right, newcomer)) {
            assertEquals(1, inbox.stream().filter(n -> n.event() == Participant.Event.RESEARCH_CANCELLED).count());
            assertFalse(inbox.stream().anyMatch(n -> n.event() == Participant.Event.RESEARCH_RESULT));
        }
    }
}
