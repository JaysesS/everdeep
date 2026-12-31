package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class PauseTest {
    private final UUID one = new UUID(1, 2);
    private final UUID two = new UUID(2, 3);
    private final UUID newcomer = new UUID(3, 4);
    private final UUID enemy = new UUID(5, 6);
    private final Cell core = new Cell(2, 68, 9);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant first = new Participant(one, Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant second = new Participant(two, Siege.Dimension.MINING, true, false, right::add);
    private final List<Participant> online = List.of(first, second);
    private final Wave wave = new Wave(3, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH)));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 400, wave));

    @ParameterizedTest
    @EnumSource(value = Siege.Dimension.class, names = {"NETHER", "END"})
    void portalTravelKeepsTheTimerRunningButReturnAfterDisconnectRequiresACommand(Siege.Dimension world) {
        siege.advance(20, online);
        assertFalse(siege.disconnected(first, List.of(second)));
        var traveller = new Participant(two, world, true, false, right::add);
        assertFalse(siege.pauseIfNeeded(List.of(traveller)));
        siege.advance(20, List.of(traveller));
        var before = right.getLast().view();
        assertEquals(wave.preparationTicks() - 40, before.ticksLeft());

        assertTrue(siege.disconnected(traveller, List.of()));
        assertFalse(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.paused());
        left.clear();
        right.clear();
        siege.onJoin(first);
        siege.onJoin(traveller);
        assertTrue(left.getFirst().paused());
        assertEquals(before, left.getFirst().view());
        assertEquals(left, right);
        var returned = List.of(first, traveller);
        assertFalse(siege.pauseIfNeeded(returned));
        assertFalse(siege.advance(1000000, returned));
        assertFalse(siege.ready(one, siege.battleId(), true, returned));
        assertEquals(before, siege.view().orElseThrow());
        assertFalse(siege.resume(newcomer, siege.battleId(), returned));
        assertFalse(siege.resume(one, siege.battleId() + 1, returned));
        assertTrue(siege.resume(one, siege.battleId(), returned));
        assertFalse(siege.resume(one, siege.battleId(), returned));
        assertFalse(siege.paused());
        assertFalse(left.getLast().paused());
        assertEquals(before, left.getLast().view());
        assertEquals(left, right);
        siege.advance(1, returned);
        assertEquals(before.ticksLeft() - 1, siege.view().orElseThrow().ticksLeft());
    }

    @Test
    void observerAndNewPlayerCannotRestartOrChangeTheBattle() {
        siege.advance(wave.preparationTicks(), online);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.defenderDied(two));
        var observer = new Participant(two, Siege.Dimension.OVERWORLD, true, false, right::add);
        var late = new Participant(newcomer, Siege.Dimension.END, true, false, notice -> {});
        var waiting = List.of(observer, late);
        var before = siege.view().orElseThrow();
        assertTrue(siege.pauseIfNeeded(waiting));
        assertTrue(right.getLast().paused());
        long battle = siege.battleId();
        assertFalse(siege.resume(two, battle, waiting));
        assertFalse(siege.resume(newcomer, battle, waiting));
        assertFalse(siege.resume(one, battle, waiting));
        assertTrue(siege.activeArea(online).isEmpty());
        assertFalse(siege.deploy(group -> fail()));
        var attack = new CoreAttack(enemy, 2.5, 69, 9.5, cell -> true);
        assertTrue(siege.strikeCore(20, List.of(attack), online).isEmpty());
        assertFalse(siege.defenderDied(one));
        assertFalse(siege.enemyDied(enemy, online));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(online));
        assertEquals(0, siege.history().defeats());
        assertEquals(before, siege.view().orElseThrow());

        siege.onJoin(first);
        assertTrue(left.getLast().paused());
        assertTrue(siege.resume(one, battle, online));
        assertEquals(before, left.getLast().view());
        assertEquals(left.getLast(), right.getLast());
        assertFalse(siege.strikeCore(20, List.of(attack), online).isEmpty());
        assertTrue(siege.deploy(group -> new UUID(10, 11)));
        assertEquals(2, siege.view().orElseThrow().deployed());
    }

    @Test
    void aPendingDefeatIsNeverConvertedToAPause() {
        siege.advance(wave.preparationTicks(), online);
        siege.defenderDied(one);
        siege.defenderDied(two);
        assertFalse(siege.pauseIfNeeded(List.of()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of()));
        assertFalse(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.paused());
    }

    @Test
    void storageRepairAndTravelCannotChangeEitherWorldUntilResume() {
        siege.deliver("minecraft:raw_iron", 34, online);
        var exit = new Cell(0, 61, 0);
        siege.restoreExpeditions(new Expeditions(exit, Map.of(two, core)));
        siege.offerRepair(first, core, enemy, false).orElseThrow();
        siege.openStorage(first, core, enemy);
        var before = siege.view().orElseThrow();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.offerRepair(first, core, newcomer, false).isEmpty());
        assertEquals(CoreRepair.Result.CLOSED, siege.repair(one, enemy, CoreRepair.Payment.GOLD, p -> fail(), online));
        assertFalse(siege.openStorage(first, core, newcomer));
        assertEquals(0, siege.withdraw(one, enemy, 0, "minecraft:raw_iron", n -> fail(), online));
        assertFalse(siege.deliver("minecraft:raw_iron", 20, online));
        assertEquals(Expeditions.Result.CLOSED, siege.useGate(one, first.dimension(), core, null));
        assertEquals(Expeditions.Result.CLOSED, siege.useGate(two, second.dimension(), exit, null));
        assertFalse(siege.leaveMine(two, core, p -> fail(), p -> fail(), p -> fail()));
        assertEquals(Siege.MineLogin.STAY, siege.resumeMine(two, 0, core));
        assertEquals(before, siege.view().orElseThrow());
        assertTrue(siege.resume(two, siege.battleId(), online));
        assertTrue(siege.openStorage(first, core, newcomer));
        assertEquals(34, siege.withdraw(one, newcomer, 0, "minecraft:raw_iron", n -> n, online));
    }

    private Siege.View rewardTime() {
        siege.advance(wave.preparationTicks(), online);
        var ids = List.of(enemy, newcomer).iterator();
        siege.deploy(group -> ids.next());
        siege.enemyDied(enemy, online);
        siege.enemyDied(newcomer, online);
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        siege.advanceVote(20, online, n -> fail());
        return siege.view().orElseThrow();
    }

    @Test
    void theLastLivingVoterLeavingPausesTheVoteEvenWithAPendingRespawn() {
        var before = rewardTime();
        var dead = new Participant(two, Siege.Dimension.OVERWORLD, false, false, right::add);
        assertTrue(siege.disconnected(first, List.of(dead)));
        assertTrue(right.getLast().paused());
        siege.advanceVote(before.ticksLeft(), List.of(dead), n -> fail());
        assertFalse(siege.resume(two, siege.battleId(), List.of(dead)));
        assertTrue(siege.resume(two, siege.battleId(), List.of(second)));
        assertEquals(before, right.getLast().view());
    }

    @Test
    void onlyAVoterCanResumeRewardTime() {
        var before = rewardTime();
        var late = new Participant(newcomer, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        assertTrue(siege.pauseIfNeeded(List.of(late)));
        siege.advanceVote(before.ticksLeft(), online, n -> fail());
        assertFalse(siege.vote(3, one, WaveRewards.Bonus.CORE, online, n -> fail()));
        assertFalse(siege.renewMine(Set.of(), List.of(), n -> fail()));
        assertFalse(siege.resume(newcomer, siege.battleId(), List.of(late)));
        assertEquals(before, siege.view().orElseThrow());
        assertTrue(siege.resume(two, siege.battleId(), online));
        siege.advanceVote(1, online, n -> fail());
        assertEquals(before.ticksLeft() - 1, siege.view().orElseThrow().ticksLeft());
    }

    @Test
    void theLastLivingPlayerLeavingDuringRespawnPausesPreparation() {
        var dead = new Participant(two, Siege.Dimension.OVERWORLD, false, false, right::add);
        var waiting = List.of(dead);
        assertFalse(siege.pauseIfNeeded(List.of(first, dead)));
        var before = siege.view().orElseThrow();
        assertTrue(siege.disconnected(first, waiting));
        assertTrue(right.getLast().paused());
        assertFalse(siege.resume(two, siege.battleId(), waiting));
        siege.onJoin(first);
        assertFalse(siege.advance(1000, List.of(first, dead)));
        assertEquals(before, siege.view().orElseThrow());
        assertTrue(siege.resume(one, siege.battleId(), List.of(first, dead)));
    }

    @Test
    void anOrdinarySoloDeathWithNoDisconnectKeepsThePreparationTimer() {
        var dead = new Participant(one, Siege.Dimension.OVERWORLD, false, false, left::add);
        var waiting = List.of(dead);
        assertFalse(siege.pauseIfNeeded(waiting));
        assertFalse(siege.advance(wave.preparationTicks(), waiting));
        assertEquals(0, siege.view().orElseThrow().ticksLeft());
        assertTrue(siege.advance(1, List.of(first)));
    }
}
