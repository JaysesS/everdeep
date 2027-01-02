package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Siege.Admission.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static org.junit.jupiter.api.Assertions.*;

class ObserverTest {
    private final UUID first = new UUID(3, 5);
    private final UUID second = new UUID(3, 6);
    private final UUID enemy = new UUID(3, 7);
    private final Cell core = new Cell(1, 70, 7);
    private final Wave wave = new Wave(3, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private final BaseAssets treasury = new BaseAssets(37, Set.of(), Map.of());
    private final WaveRewards rewards = new WaveRewards(Map.of(WaveRewards.Bonus.HEART, 2), null, Map.of());
    private final Siege siege = new Siege(ZOMBIES, new Siege.View(core, 860, wave, 40, Siege.Stage.PREPARATION,
            Set.of(), Set.of(), 0, Map.of(), rewards, treasury));
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant builder = new Participant(first, OVERWORLD, true, false, left::add);
    private final Participant ally = new Participant(second, OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(builder, ally);

    private void fall() {
        assertTrue(siege.advance(40, team));
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.defenderDied(builder));
        assertEquals(OBSERVER, left.getLast().view().admission(first));
    }

    @Test
    void victoryWaitsForSafeGroundAndReturnsTheObserverOnlyOnceBeforeTheVote() {
        fall();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var clearing = left.getLast().view();
        long coins = clearing.assets().coins();
        assertTrue(coins > treasury.coins());
        assertTrue(clearing.watchOnly(first));
        assertNotEquals(VOTER, right.getLast().view().admission(second));
        assertFalse(siege.vote(3, second, WaveRewards.Bonus.CORE, team, n -> fail()));
        assertFalse(siege.openVote(team));
        var exit = new Cell(core.x() + 4, core.y(), core.z());
        var farther = new Cell(core.x(), core.y() + 4, core.z() + 4);
        assertFalse(siege.revive(first, core, point -> new ReturnPoint.Landing(true, 0, false, false),
                origin -> fail(), p -> fail()));
        var moves = new ArrayList<ReturnPoint>();
        assertTrue(siege.revive(first, core, point -> Set.of(exit, farther).contains(point.feet())
                        ? new ReturnPoint.Landing(true, 0, true, false) : ReturnPoint.Landing.BLOCKED,
                origin -> fail(), moves::add));
        assertEquals(List.of(new ReturnPoint(OVERWORLD, exit)), moves);
        assertTrue(siege.openVote(team));
        assertFalse(siege.openVote(team));
        var restored = left.getLast().view();
        assertEquals(restored, right.getLast().view());
        assertEquals(860, restored.health());
        assertEquals(new BaseAssets(coins, Set.of(), Map.of()), restored.assets());
        assertEquals(rewards.extraHealth(), restored.rewards().extraHealth());
        assertEquals(VOTER, restored.admission(first));
        assertEquals(VOTER, restored.admission(second));
        assertFalse(restored.watchOnly(first));
        assertTrue(siege.vote(3, first, WaveRewards.Bonus.DAMAGE, team, n -> fail()));
        assertTrue(siege.vote(3, second, WaveRewards.Bonus.DAMAGE, team, n -> fail()));
        assertEquals(PREPARING, left.getLast().view().admission(first));
        assertTrue(siege.renewMine(Set.of(), List.of(), n ->
                new MiningPortals.Platform(core, MiningPortalsTest.READY)));
        assertTrue(siege.ready(first, siege.battleId(), true, team));
        assertTrue(siege.ready(second, siege.battleId(), true, team));
        assertEquals(DEFENDER, left.getLast().view().admission(first));
        assertFalse(siege.revive(first, core, p -> fail(), origin -> fail(), p -> fail()));
        assertEquals(new Siege.History(0, 3), siege.history());
    }

    @Test
    void aLaterDefeatCancelsTheReturnOfAnOfflineObserver() {
        fall();
        var originalDeath = new Siege.Observation(siege.nextRevival(first), 0, true);
        var online = List.of(ally);
        assertTrue(siege.enemyDied(enemy, online));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        assertTrue(siege.vote(3, second, WaveRewards.Bonus.CORE, online, n -> fail()));
        assertTrue(siege.renewMine(Set.of(), List.of(), n ->
                new MiningPortals.Platform(core, MiningPortalsTest.READY)));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(online));
        assertFalse(siege.reconcileRevival(first, originalDeath));
        assertFalse(siege.revive(first, core, p -> fail(), origin -> fail(), p -> fail()));
        assertTrue(siege.lastDefeat().orElseThrow().revivals().isEmpty());
    }

    @Test
    void aLateReturnInANewBattleGrantsHeartsButNoNewAdmission() {
        fall();
        var online = List.of(ally);
        assertTrue(siege.enemyDied(enemy, online));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        assertTrue(siege.vote(3, second, WaveRewards.Bonus.HEART, online, n -> fail()));
        assertTrue(siege.renewMine(Set.of(), List.of(), n ->
                new MiningPortals.Platform(core, MiningPortalsTest.READY)));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
        siege.onJoin(builder);
        var status = left.getLast().view();
        assertEquals(RETURNING, status.admission(first));
        int previous = rewards.extraHealth();
        assertTrue(status.rewards().extraHealth() > previous);
        assertEquals(status.rewards().extraHealth(),
                siege.applyHearts(first, 1, previous, previous, true).orElseThrow().extra());
        assertTrue(siege.revive(first, core, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> true));
        siege.onJoin(builder);
        assertEquals(WAITING, left.getLast().view().admission(first));
        assertTrue(left.getLast().view().watchOnly(first));
        assertFalse(siege.revive(first, core, p -> fail(), origin -> fail(), p -> fail()));
    }

    @Test
    void aBlockedPlatformExpandsTheSearchBeforeBuildingAboveTheWalls() {
        fall();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var clearing = new ReturnPoint(OVERWORLD, new Cell(core.x() + 9, core.y(), core.z()));
        var moves = new ArrayList<ReturnPoint>();
        assertTrue(siege.revive(first, core, p -> clearing.equals(p) ? new ReturnPoint.Landing(true, 0, true, false)
                : ReturnPoint.Landing.BLOCKED, origin -> fail("nearest clearing is accessible"), moves::add));
        assertEquals(List.of(clearing), moves);
    }

    @Test
    void restartingTheSameBattleWithoutTheFallenPlayerRestoresThemBeforeWaiting() {
        var preparation = siege.view().orElseThrow();
        fall();
        var restored = new Siege(ZOMBIES, preparation);
        assertTrue(restored.advance(40, List.of(ally)));
        assertTrue(restored.reconcileRevival(first, new Siege.Observation(siege.nextRevival(first), 0, true)));
        restored.onJoin(builder);
        assertEquals(RETURNING, left.getLast().view().admission(first));
        var rollback = left.getLast().view().revivals().get(first);
        assertTrue(restored.revive(first, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                origin -> fail(), p -> true));
        restored.onJoin(builder);
        assertEquals(WAITING, left.getLast().view().admission(first));
        assertTrue(restored.deploy(group -> enemy));
        assertTrue(restored.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, restored.finishBattle(team));
        assertTrue(restored.vote(3, second, WaveRewards.Bonus.HEART, team, n -> fail()));
        assertFalse(restored.reconcileRevival(first, new Siege.Observation(rollback, 0, false)));
        assertEquals(PREPARING, restored.view().orElseThrow().admission(first));
    }

    @Test
    void aCaveBelowTheSharedSpawnCannotReplaceTheLastResortSurface() {
        fall();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var spawn = new Cell(100, 64, 100);
        var cave = new ReturnPoint(OVERWORLD, new Cell(100, 60, 100));
        var surface = new ReturnPoint(OVERWORLD, new Cell(100, 72, 100));
        var moves = new ArrayList<ReturnPoint>();
        assertTrue(siege.revive(first, spawn, p -> p.equals(cave) || p.equals(surface)
                        ? new ReturnPoint.Landing(true, 0, true, false) : ReturnPoint.Landing.BLOCKED,
                origin -> new ReturnPoint.Surface(origin.equals(spawn) ? surface : null, false), moves::add));
        assertEquals(List.of(surface), moves);
    }

    @Test
    void aLoadingSurfaceKeepsPriorityOverTheSharedSpawn() {
        fall();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var spawn = new Cell(100, 64, 100);
        var origins = new ArrayList<Cell>();
        assertFalse(siege.revive(first, spawn, p -> ReturnPoint.Landing.BLOCKED, origin -> {
            origins.add(origin);
            return new ReturnPoint.Surface(null, true);
        }, p -> fail()));
        assertEquals(List.of(core), origins);
        var moves = new ArrayList<ReturnPoint>();
        origins.clear();
        assertTrue(siege.revive(first, spawn, p -> spawn.equals(p.feet())
                        ? new ReturnPoint.Landing(true, 0, true, false) : ReturnPoint.Landing.BLOCKED,
                origin -> {
                    origins.add(origin);
                    return new ReturnPoint.Surface(origin.equals(spawn) ? new ReturnPoint(OVERWORLD, spawn) : null, false);
                }, moves::add));
        assertEquals(List.of(core, spawn), origins);
        assertEquals(List.of(new ReturnPoint(OVERWORLD, spawn)), moves);
    }

    @Test
    void aCancelledOrNestedTransferCanOnlyCompleteOnce() {
        fall();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var surface = new ReturnPoint(OVERWORLD, new Cell(1, 85, 7));
        var ground = new ReturnPoint.Landing(true, 0, true, false);
        assertFalse(siege.revive(first, core, p -> ground, origin -> fail(), p -> false));
        assertFalse(siege.openVote(team));
        assertTrue(siege.revive(first, core, p -> surface.equals(p) ? ground : ReturnPoint.Landing.BLOCKED,
                origin -> new ReturnPoint.Surface(surface, false), point -> {
                    assertEquals(surface, point);
                    assertFalse(siege.revive(first, core, p -> fail("nested transfer"), origin -> fail(), p -> fail()));
                    return true;
                }));
        assertTrue(siege.openVote(team));
    }

    @Test
    void aLateObserverWhoCannotYetVoteDoesNotDelayTheUnanimousChoice() {
        fall();
        var survivors = List.of(ally);
        assertTrue(siege.enemyDied(enemy, survivors));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(survivors));
        siege.onJoin(builder);
        assertEquals(RETURNING, left.getLast().view().admission(first));
        assertFalse(siege.revive(first, core, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> false));
        assertTrue(siege.vote(3, second, WaveRewards.Bonus.DAMAGE, team, n -> fail()));
        assertEquals(Siege.Stage.PREPARATION, right.getLast().view().stage());
        assertEquals(RETURNING, left.getLast().view().admission(first));
        assertEquals(WaveRewards.Bonus.DAMAGE, right.getLast().view().rewards().last());
    }

    @Test
    void anObserverRejoiningDuringVotingCanVoteAfterReturningToTheCore() {
        fall();
        var survivors = List.of(ally);
        assertTrue(siege.enemyDied(enemy, survivors));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(survivors));
        var reward = right.getLast().view();
        siege.advanceVote(reward.ticksLeft() - 2, survivors, n -> fail());
        siege.onJoin(builder);
        assertEquals(RETURNING, left.getLast().view().admission(first));
        assertFalse(siege.vote(3, first, WaveRewards.Bonus.CORE, team, n -> fail()));
        siege.advanceVote(1, team, n -> 0);
        assertEquals(1, siege.view().orElseThrow().ticksLeft());
        assertTrue(siege.revive(first, core, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> true));
        assertTrue(siege.vote(3, first, WaveRewards.Bonus.CORE, team, n -> fail()));
        siege.advanceVote(1, team, n -> fail());
        assertEquals(PREPARING, left.getLast().view().admission(first));
        assertEquals(WaveRewards.Bonus.CORE, left.getLast().view().rewards().last());
    }

    @Test
    void aLateLoginCannotExtendAnOpenVoteOrLoseTheReturnToTheCore() {
        fall();
        var survivors = List.of(ally);
        assertTrue(siege.enemyDied(enemy, survivors));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(survivors));
        var reward = right.getLast().view();
        siege.advanceVote(reward.ticksLeft() - 1, survivors, n -> fail());
        siege.onJoin(builder);
        assertFalse(siege.revive(first, core, p -> new ReturnPoint.Landing(true, 0, false, false), origin -> fail(), p -> fail()));
        siege.advanceVote(1, team, n -> 0);
        assertEquals(Siege.Stage.PREPARATION, left.getLast().view().stage());
        assertEquals(RETURNING, left.getLast().view().admission(first));
        assertTrue(siege.revive(first, core, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> true));
        siege.onJoin(builder);
        assertEquals(PREPARING, left.getLast().view().admission(first));
    }

    @Test
    void returningAloneAfterSavingVictoryCanResumeBeforeOpeningTheVote() {
        fall();
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var returned = new Participant(first, OVERWORLD, true, true, left::add);
        assertTrue(siege.pauseIfNeeded(List.of()));
        siege.onJoin(returned);
        assertTrue(left.getLast().paused());
        assertFalse(siege.revive(first, core, p -> fail(), origin -> fail(), p -> fail()));
        assertTrue(siege.resume(first, siege.battleId(), List.of(returned)));
        assertFalse(siege.openVote(List.of(returned)));
        assertTrue(siege.revive(first, core, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> true));
        assertTrue(siege.openVote(List.of(builder)));
        assertEquals(VOTER, left.getLast().view().admission(first));
    }

    @Test
    void theFallenDefenderCanOnlyWatchEvenAfterRejoining() {
        fall();
        assertTrue(left.getLast().view().watchOnly(first));
        assertFalse(siege.disconnected(builder, List.of(ally)));
        siege.onJoin(builder);
        var view = left.getLast().view();
        assertTrue(view.watchOnly(first));
        var restoredHearts = siege.applyHearts(first, 1, 0, 0, true).orElseThrow();
        assertEquals(rewards.extraHealth(), restoredHearts.extra());
        assertEquals(1, restoredHearts.health());
        assertFalse(view.watchOnly(second));
        assertFalse(siege.openStorage(builder, core, first));
        assertTrue(siege.offerRepair(builder, core, first, false).isEmpty());
        assertFalse(siege.defenderDied(builder));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(860, view.health());
        assertEquals(treasury, view.assets());
        assertTrue(siege.pendingReturns().isEmpty());
    }
}
