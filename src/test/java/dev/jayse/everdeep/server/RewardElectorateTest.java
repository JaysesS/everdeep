package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RewardPackets.Choice;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.WaveRewards.Bonus.*;
import static org.junit.jupiter.api.Assertions.*;

class RewardElectorateTest {
    private final Cell core = new Cell(2, 70, 5);
    private final Wave wave = new Wave(3, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private SiegeData data = new SiegeData(new Siege(ZOMBIES, Siege.View.preparation(core, 850, wave)));

    private final class Player {
        final List<Choice> choices = new ArrayList<>();
        final List<Component> chat = new ArrayList<>();
        final Participant member;

        Player(int id, Siege.Dimension world) {
            var display = new SiegeDisplay(bar -> {}, chat::add, choices::add, alert -> fail());
            member = new Participant(new UUID(23, id), world, true, false, notice ->
                    display.deliver(data, notice, this::current, () -> {}, () -> {}, () -> fail()));
        }

        Participant current() { return member; }

        Choice choice() { return choices.getLast(); }

        void vote(Bonus bonus, List<Participant> present) {
            var request = choice().vote(choice().options().indexOf(bonus.name()));
            assertTrue(data.siege().vote(request.ballot(), request.wave(), member.id(), request.option(),
                    request.number(), present, n -> fail()));
        }
    }

    private final Player observer = new Player(1, OVERWORLD);
    private final Player ally = new Player(2, NETHER);
    private final Player guest = new Player(3, END);
    private final List<Participant> team = List.of(observer.member, ally.member);
    private final List<Participant> everyone = List.of(observer.member, ally.member, guest.member);

    private void victory() {
        var siege = data.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemy = new UUID(88, 1);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.defenderDied(observer.member));
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertTrue(observer.choices.isEmpty());
        assertTrue(ally.choices.isEmpty());
        assertTrue(siege.revive(observer.member.id(), core, p -> new ReturnPoint.Landing(true, 0, true, false),
                origin -> fail(), p -> true));
        assertTrue(siege.openVote(team));
        data.onJoin(guest.member);
        assertEquals(observer.choice(), ally.choice());
        assertTrue(guest.choices.isEmpty());
    }

    @Test
    void theLastAbstainerLeavingImmediatelyEndsTheVoteBeforeAnyoneCanChangeIt() {
        victory();
        observer.vote(HEART, everyone);
        var remaining = List.of(observer.member, guest.member);
        var disk = new CompoundTag();
        assertFalse(data.onLogout(ally.member, remaining, () -> data.save(disk, null)));
        var result = data.siege().view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, result.stage());
        assertEquals(Map.of(HEART, 1), result.rewards().earned());
        assertEquals(result, SiegeData.load(disk, ZOMBIES).siege().view().orElseThrow());
        assertFalse(data.siege().vote(3, observer.member.id(), CORE, remaining, n -> fail()));
        assertEquals(1, observer.chat.stream().filter(SiegeMessages.result(result)::equals).count());
        assertEquals(1, guest.chat.stream().filter(SiegeMessages.result(result)::equals).count());
        assertFalse(ally.chat.contains(SiegeMessages.result(result)));
    }

    private void changeVoteAndLeave() {
        victory();
        var siege = data.siege();
        siege.advanceVote(100, everyone, n -> fail());
        observer.vote(CORE, everyone);
        siege.advanceVote(80, everyone, n -> fail());
        observer.vote(HEART, everyone);
        observer.vote(HEART, everyone);
        assertEquals(51, observer.choice().seconds());
        assertEquals(1, observer.choice().selected());
        assertEquals(-1, ally.choice().selected());
        assertTrue(guest.choices.isEmpty());
        assertFalse(siege.vote(3, guest.member.id(), HEART, everyone, n -> fail()));
        assertFalse(data.onLogout(observer.member, List.of(ally.member, guest.member), () -> {}));
        assertEquals(Siege.Stage.REWARD, siege.view().orElseThrow().stage());
    }

    @Test
    void theReturnedObserversLastVoteCountsOnceAfterRejoining() {
        changeVoteAndLeave();
        var remaining = List.of(ally.member, guest.member);
        var siege = data.siege();
        siege.advanceVote(40, remaining, n -> fail());
        assertFalse(siege.vote(3, observer.member.id(), DAMAGE, remaining, n -> fail()));
        data.onJoin(observer.member, everyone);
        assertEquals(49, observer.choice().seconds());
        assertEquals(ally.choice().seconds(), observer.choice().seconds());
        assertEquals(1, observer.choice().selected());
        assertTrue(observer.choice().open());
        var draws = new ArrayList<Integer>();
        assertTrue(siege.vote(3, ally.member.id(), DAMAGE, everyone, n -> {
            draws.add(n);
            return 1;
        }));
        assertEquals(List.of(2), draws);
        var result = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, result.stage());
        assertEquals(Map.of(DAMAGE, 1), result.rewards().earned());
        for (var player : List.of(observer, ally, guest)) {
            assertEquals(1, player.chat.stream().filter(SiegeMessages.result(result)::equals).count());
            assertTrue(player.choice().options().isEmpty());
        }
    }

    @Test
    void theAbsentVoteIsIgnoredEvenIfTheNewcomerIsPresent() {
        changeVoteAndLeave();
        var remaining = List.of(ally.member, guest.member);
        ally.vote(CORE, remaining);
        var result = data.siege().view().orElseThrow();
        assertEquals(Map.of(CORE, 1), result.rewards().earned());
        assertEquals(Siege.Stage.PREPARATION, result.stage());
        data.onJoin(observer.member);
        assertFalse(data.siege().vote(3, observer.member.id(), HEART, everyone, n -> fail()));
        assertEquals(result, data.siege().view().orElseThrow());
    }

    private void pauseAndReload() {
        changeVoteAndLeave();
        var disk = new CompoundTag();
        assertTrue(data.onLogout(ally.member, List.of(guest.member), () -> data.save(disk, null)));
        data = SiegeData.load(disk, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.paused());
        data.onJoin(guest.member);
        assertFalse(siege.resume(guest.member.id(), siege.battleId(), List.of(guest.member)));
        assertNull(SiegePause.control(siege, guest.member).getStyle().getClickEvent());
        assertTrue(guest.choices.isEmpty());
        siege.advanceVote(1200, List.of(guest.member), n -> fail());
        assertEquals(1020, siege.view().orElseThrow().ticksLeft());
        observer.choices.clear();
        data.onJoin(observer.member);
        assertTrue(observer.choices.isEmpty());
        assertNotNull(SiegePause.control(siege, observer.member).getStyle().getClickEvent());
        assertFalse(siege.vote(3, observer.member.id(), CORE, everyone, n -> fail()));
    }

    @Test
    void thePausedVoteContinuesOnlyOnAVotersCommand() {
        pauseAndReload();
        data.onJoin(ally.member);
        var siege = data.siege();
        assertFalse(siege.resume(guest.member.id(), siege.battleId(), everyone));
        assertTrue(siege.resume(ally.member.id(), siege.battleId(), everyone));
        assertFalse(siege.paused());
        assertEquals(51, observer.choice().seconds());
        assertEquals(51, ally.choice().seconds());
        assertEquals(1, observer.choice().selected());
        assertEquals(-1, ally.choice().selected());
        assertTrue(guest.choices.isEmpty());
        observer.vote(DAMAGE, everyone);
        ally.vote(DAMAGE, everyone);
        assertEquals(Map.of(DAMAGE, 1), siege.view().orElseThrow().rewards().earned());
    }

    @Test
    void resumingWithOnlyTheVoterWhoAlreadyVotedGivesTheResultImmediately() {
        pauseAndReload();
        var siege = data.siege();
        var present = List.of(observer.member, guest.member);
        assertTrue(siege.resume(observer.member.id(), siege.battleId(), present));
        assertEquals(Map.of(HEART, 1), siege.view().orElseThrow().rewards().earned());
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
        assertEquals(1, observer.choices.size());
        assertTrue(observer.choice().options().isEmpty());
    }

    @Test
    void anUnpausedVoteWithNobodyEligibleWaitsForTimeoutAndIgnoresOfflineVotes() {
        changeVoteAndLeave();
        var siege = data.siege();
        var remaining = List.of(guest.member);
        siege.advanceVote(1019, remaining, n -> fail());
        assertEquals(1, siege.view().orElseThrow().ticksLeft());
        assertTrue(guest.choices.isEmpty());
        var draws = new ArrayList<Integer>();
        siege.advanceVote(1, remaining, n -> {
            draws.add(n);
            return 2;
        });
        assertEquals(List.of(3), draws);
        var result = siege.view().orElseThrow();
        assertEquals(Map.of(DAMAGE, 1), result.rewards().earned());
        assertEquals(Siege.Stage.PREPARATION, result.stage());
        assertTrue(guest.chat.contains(SiegeMessages.result(result)));
    }

    @Test
    void aLateObserverCannotResumeAnAlreadyOpenBallotBeforeTheReturn() {
        var siege = data.siege();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemy = new UUID(88, 1);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.defenderDied(observer.member));
        var solo = List.of(ally.member);
        assertFalse(siege.disconnected(observer.member, solo));
        assertTrue(siege.enemyDied(enemy, solo));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(solo));
        assertEquals(Siege.Stage.REWARD, siege.view().orElseThrow().stage());
        assertTrue(siege.disconnected(ally.member, List.of(guest.member)));
        data.onJoin(observer.member);
        assertEquals(Siege.Admission.RETURNING, siege.view().orElseThrow().admission(observer.member.id()));
        assertNull(SiegePause.control(siege, observer.member).getStyle().getClickEvent());
        assertFalse(siege.resume(observer.member.id(), siege.battleId(), List.of(observer.member, guest.member)));
        assertTrue(observer.choices.isEmpty());
        data.onJoin(ally.member);
        assertTrue(siege.resume(ally.member.id(), siege.battleId(), everyone));
        assertEquals(60, ally.choice().seconds());
        assertTrue(observer.choices.isEmpty());
        assertTrue(siege.revive(observer.member.id(), core, p -> new ReturnPoint.Landing(true, 0, true, false),
                origin -> fail(), p -> true));
        data.afterReturn(observer.member, everyone);
        assertEquals(ally.choice(), observer.choice());
    }

    @Test
    void redeliveringAnOlderClickCannotUndoTheNewerVoteAfterReload() {
        victory();
        var first = observer.choice().vote(0);
        observer.vote(CORE, everyone);
        observer.vote(HEART, everyone);
        data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        data.onJoin(observer.member, everyone);
        assertEquals(1, observer.choice().selected());
        var siege = data.siege();
        assertFalse(siege.vote(first.ballot(), first.wave(), observer.member.id(), first.option(), first.number(),
                everyone, n -> fail()));
        ally.vote(HEART, everyone);
        assertEquals(Map.of(HEART, 1), siege.view().orElseThrow().rewards().earned());
    }

    @Test
    void twoClicksBeforeAcknowledgementHaveDistinctNumbersAndRejoiningContinuesTheSequence() {
        victory();
        var siege = data.siege();
        siege.advanceVote(1, everyone, n -> fail());
        var shown = observer.choice();
        var first = shown.vote(0);
        var second = shown.vote(1, first.number());
        assertFalse(siege.vote(second.ballot(), second.wave(), observer.member.id(), second.option(), second.number(),
                everyone, n -> fail()));
        assertTrue(siege.vote(first.ballot(), first.wave(), observer.member.id(), first.option(), first.number(),
                everyone, n -> fail()));
        assertTrue(siege.vote(second.ballot(), second.wave(), observer.member.id(), second.option(), second.number(),
                everyone, n -> fail()));
        assertFalse(siege.vote(second.ballot(), second.wave(), observer.member.id(), second.option(), second.number(),
                everyone, n -> fail()));
        data.onJoin(observer.member, everyone);
        assertEquals(1, observer.choice().selected());
        assertEquals(3, observer.choice().vote(2).number());
        assertEquals(1, ally.choice().vote(2).number());
        observer.vote(DAMAGE, everyone);
        ally.vote(DAMAGE, everyone);
        assertEquals(Map.of(DAMAGE, 1), siege.view().orElseThrow().rewards().earned());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theOnlyReturningVoterClosesTheVoteBeforeTheNextLoginInTheSameTick(boolean delayedReturn) {
        var siege = data.siege();
        assertTrue(siege.advance(wave.preparationTicks(), everyone));
        var enemy = new UUID(88, 1);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.defenderDied(guest.member));
        assertFalse(siege.disconnected(guest.member, team));
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        observer.vote(HEART, team);
        assertFalse(siege.disconnected(observer.member, List.of(ally.member)));
        var pending = new Participant(guest.member.id(), END, true, true, guest.member.receive());
        data.onJoin(pending, List.of(ally.member, pending));
        assertFalse(siege.disconnected(ally.member, List.of(pending)));
        siege.advanceVote(20, List.of(pending), n -> fail());
        assertEquals(1180, siege.view().orElseThrow().ticksLeft());
        observer.choices.clear();
        var returned = List.of(observer.member, pending);
        if (delayedReturn) {
            var death = new Siege.Observation(new Siege.Revival(siege.battleId() - 1, false, 1), 0, true);
            assertTrue(siege.reconcileRevival(observer.member.id(), death));
            data.onJoin(observer.member, returned);
            assertTrue(observer.choices.isEmpty());
            assertTrue(siege.revive(observer.member.id(), core, p -> new ReturnPoint.Landing(true, 0, true, false),
                    origin -> fail(), p -> true));
            data.afterReturn(observer.member, returned);
        } else data.onJoin(observer.member, returned);
        var result = siege.view().orElseThrow();
        assertEquals(Map.of(HEART, 1), result.rewards().earned());
        assertEquals(Siege.Stage.PREPARATION, result.stage());
        assertEquals(1, result.wave().participants());
        assertEquals(List.of(Choice.closed(siege.battleId(), 3)), observer.choices);
        assertTrue(guest.chat.contains(SiegeMessages.result(result)));
        assertFalse(siege.vote(3, observer.member.id(), DAMAGE, returned, n -> fail()));
        data.onJoin(ally.member, List.of(observer.member, pending, ally.member));
        siege.advanceVote(1, List.of(observer.member, pending, ally.member), n -> fail());
        assertEquals(result, siege.view().orElseThrow());
    }
}
