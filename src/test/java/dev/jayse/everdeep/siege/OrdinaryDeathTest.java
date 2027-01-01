package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class OrdinaryDeathTest {
    private final UUID id = new UUID(3, 5);
    private final Cell core = new Cell(1, 70, 7);
    private final Wave wave = new Wave(3, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private final BaseAssets treasury = new BaseAssets(37, Set.of(), Map.of());
    private final Siege siege = new Siege(ZOMBIES, new Siege.View(core, 860, wave, 40, Siege.Stage.PREPARATION,
            Set.of(), Set.of(), 0, Map.of(), WaveRewards.NONE, treasury));
    private final List<Participant.Notice> updates = new ArrayList<>();
    private final Participant dead = new Participant(id, Siege.Dimension.MINING, false, false, updates::add);
    private final Participant alive = new Participant(id, Siege.Dimension.OVERWORLD, true, false, updates::add);

    @Test
    void delayedSoloRespawnStartsTheWaitingWaveOnlyOnce() {
        var waiting = List.of(dead);
        assertFalse(siege.defenderDied(dead));
        assertFalse(siege.advance(50, waiting));
        assertFalse(siege.advance(20, waiting));
        assertEquals(0, siege.view().orElseThrow().ticksLeft());
        assertFalse(siege.ready(id, siege.battleId(), true, List.of(alive)));
        assertFalse(siege.openStorage(alive, core, id));
        assertFalse(siege.canStayInMine(0));
        updates.clear();
        assertTrue(siege.respawn(alive, List.of(alive)));
        assertEquals(1, updates.size());
        var battle = updates.getFirst().view();
        assertEquals(Siege.Stage.BATTLE, battle.stage());
        assertEquals(Siege.Admission.DEFENDER, battle.admission(id));
        assertEquals(wave, battle.wave());
        assertEquals(treasury, battle.assets());
        assertTrue(siege.deploy(group -> new UUID(3, 6)));
        assertFalse(siege.respawn(alive, List.of(alive)));
        assertFalse(siege.advance(1, List.of(alive)));
        assertFalse(siege.deploy(group -> fail("already deployed")));
        assertEquals(1, siege.view().orElseThrow().remaining());
        assertEquals(0, siege.history().defeats());
    }

    @Test
    void respawnWhilePausedDoesNotStartTheWaveBeforeManualResume() {
        assertFalse(siege.advance(40, List.of(dead)));
        assertTrue(siege.disconnected(dead, List.of()));
        var team = List.of(alive);
        assertFalse(siege.respawn(alive, team));
        assertTrue(updates.getLast().paused());
        assertEquals(Siege.Stage.PREPARATION, updates.getLast().view().stage());
        assertTrue(siege.resume(id, siege.battleId(), team));
        assertTrue(siege.advance(1, team));
        assertEquals(Siege.Stage.BATTLE, updates.getLast().view().stage());
    }

    @Test
    void aMinerRespawningAfterTheAlliesLostSeesTheOutcomeWithoutAnotherLoss() {
        var ally = new Participant(new UUID(3, 6), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var team = List.of(dead, ally);
        assertFalse(siege.defenderDied(dead));
        assertTrue(siege.advance(40, team));
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        var defeat = siege.lastDefeat().orElseThrow();
        updates.clear();
        assertFalse(siege.respawn(alive, List.of(alive)));
        assertEquals(1, updates.size());
        assertEquals(defeat, updates.getFirst().view());
        assertEquals(Siege.Admission.DEFEATED, defeat.admission(id));
        assertEquals(1, siege.history().defeats());
        assertEquals(Set.of(ally.id()), siege.pendingReturns());
    }

    @Test
    void deathDuringTheVoteKeepsTheChoiceAndCanCarryOverIntoPreparation() {
        var team = List.of(alive);
        var waiting = new Participant(id, Siege.Dimension.OVERWORLD, false, false, updates::add);
        assertTrue(siege.advance(40, team));
        var mob = new UUID(3, 6);
        assertTrue(siege.deploy(group -> mob));
        assertTrue(siege.enemyDied(mob, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var reward = siege.view().orElseThrow();
        assertFalse(siege.defenderDied(waiting));
        assertFalse(siege.pauseIfNeeded(List.of(waiting)));
        siege.advanceVote(12, List.of(waiting), n -> fail());
        updates.clear();
        assertFalse(siege.respawn(alive, team));
        assertEquals(Siege.Admission.VOTER, updates.getFirst().view().admission(id));
        assertFalse(updates.getFirst().announcement(), "respawn must not reopen a dismissed vote");
        assertEquals(reward.ticksLeft() - 12, updates.getFirst().view().ticksLeft());
        assertTrue(reward.assets().coins() > treasury.coins());
        var afterKill = new BaseAssets(reward.assets().coins(), Set.of(), Map.of());
        assertEquals(afterKill, updates.getFirst().view().assets());
        assertFalse(siege.defenderDied(waiting));
        siege.advanceVote(reward.ticksLeft(), List.of(waiting), n -> 1);
        var preparation = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, preparation.stage());
        updates.clear();
        assertFalse(siege.respawn(alive, team));
        assertEquals(1, updates.size());
        assertEquals(preparation, updates.getLast().view());
        assertEquals(860, preparation.health());
        assertEquals(afterKill, preparation.assets());
        assertTrue(preparation.fallen().isEmpty());
        assertEquals(0, siege.history().defeats());
        assertTrue(siege.pendingReturns().isEmpty());
    }

    @Test
    void returningFromAnOrdinaryDeathImmediatelyRestoresTheRemainingCountdown() {
        var before = siege.view().orElseThrow();
        assertFalse(siege.defenderDied(dead));
        assertFalse(siege.pauseIfNeeded(List.of(dead)));
        assertEquals(before, siege.view().orElseThrow());
        assertFalse(siege.advance(7, List.of(dead)));
        updates.clear();
        assertFalse(siege.respawn(alive, List.of(alive)));
        assertEquals(1, updates.size());
        var restored = updates.getFirst().view();
        assertEquals(Siege.Admission.PREPARING, restored.admission(id));
        assertEquals(33, restored.ticksLeft());
        assertEquals(core, restored.center());
        assertEquals(860, restored.health());
        assertEquals(treasury, restored.assets());
        assertEquals(wave, restored.wave());
        assertEquals(new Siege.History(0, 0), siege.history());
        assertTrue(siege.pendingReturns().isEmpty());
    }
}
