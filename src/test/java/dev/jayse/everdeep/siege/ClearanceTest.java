package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ClearanceTest {
    private final UUID first = new UUID(1, 1);
    private final UUID second = new UUID(1, 2);
    private final List<Participant.Notice> messages = new ArrayList<>();
    private final List<Participant.Notice> otherMessages = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(first, Siege.Dimension.OVERWORLD, true, false, messages::add),
            new Participant(second, Siege.Dimension.MINING, true, false, otherMessages::add));
    private final UUID front = new UUID(2, 1);
    private final UUID reserve = new UUID(2, 2);
    private final UUID ordinary = new UUID(3, 1);

    private Siege battle() {
        var group = new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH);
        var announced = new Wave(1, 2, List.of(group));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(new Cell(1, 65, 1), 900, announced));
        assertTrue(siege.advance(announced.preparationTicks(), team));
        return siege;
    }

    @Test
    void onlyTheFinalWaveEnemyOpensOneRewardChoice() {
        var siege = battle();
        var firstGroup = new LinkedList<>(List.of(front));
        siege.deploy(group -> firstGroup.poll());
        assertFalse(siege.enemyDied(ordinary, team));
        assertTrue(siege.enemyDied(front, team));
        assertFalse(siege.enemyDied(front, team));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(Siege.Stage.BATTLE, siege.view().orElseThrow().stage());
        assertEquals(1, siege.view().orElseThrow().remaining());
        assertEquals(siege.view().orElseThrow(), messages.getLast().view());
        assertEquals(messages, otherMessages);

        siege = new Siege(ZOMBIES, siege.view().orElseThrow());
        siege.deploy(group -> reserve);
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertTrue(siege.enemyDied(reserve, team));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(List.of(new Participant(ordinary, Siege.Dimension.END, true, false, messages::add))));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertEquals(Siege.Stage.REWARD, siege.view().orElseThrow().stage());
        assertEquals(0, siege.view().orElseThrow().remaining());
        assertFalse(siege.enemyDied(reserve, team));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
    }

    @Test
    void bothDefendersReceiveOneChoiceOneEffectAndOneNewCountdown() {
        var siege = battle();
        var group = new LinkedList<>(List.of(front, reserve));
        siege.deploy(ignored -> group.poll());
        siege.enemyDied(front, team);
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(Siege.Stage.BATTLE, messages.getLast().view().stage());
        siege.enemyDied(reserve, team);
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        var choice = messages.getLast().view();
        assertTrue(messages.getLast().announcement());
        assertEquals(Siege.Stage.REWARD, choice.stage());
        assertEquals(messages, otherMessages);
        assertTrue(choice.rewards().options().contains(WaveRewards.Bonus.CORE));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(1, messages.stream().filter(m -> m.view().stage() == Siege.Stage.REWARD).count());

        assertFalse(siege.vote(2, first, WaveRewards.Bonus.CORE, team, i -> 0));
        assertFalse(siege.vote(1, ordinary, WaveRewards.Bonus.CORE, team, i -> 0));
        assertTrue(siege.vote(1, first, WaveRewards.Bonus.CORE, team, i -> 0));
        siege = new Siege(ZOMBIES, siege.view().orElseThrow());
        assertTrue(siege.vote(1, second, WaveRewards.Bonus.CORE, team, i -> 0));
        var next = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, next.stage());
        assertEquals(2, next.wave().number());
        assertEquals(next.wave().preparationTicks(), next.ticksLeft());
        assertEquals(1, next.rewards().count(WaveRewards.Bonus.CORE));
        assertEquals(WaveRewards.Bonus.CORE, next.rewards().last());
        assertTrue(next.maxHealth() > choice.maxHealth());
        assertEquals(choice.maxHealth() - choice.health(), next.maxHealth() - next.health());
        assertTrue(messages.getLast().announcement());
        assertEquals(next, messages.getLast().view());
        assertEquals(messages, otherMessages);
        assertFalse(siege.vote(1, second, WaveRewards.Bonus.CORE, team, i -> 0));
        assertFalse(siege.enemyDied(reserve, team));
        assertEquals(next, siege.view().orElseThrow());
        assertEquals(1, messages.stream().filter(m -> m.view().stage() == Siege.Stage.PREPARATION).count());
        assertEquals(messages, otherMessages);
    }

    private Siege cleared() {
        var siege = battle();
        var group = new LinkedList<>(List.of(front, reserve));
        siege.deploy(ignored -> group.poll());
        siege = new Siege(ZOMBIES, siege.view().orElseThrow());
        siege.enemyDied(front, team);
        siege.enemyDied(reserve, team);
        return siege;
    }

    @Test
    void victoryRequiresAnIntactCoreAndALivingDefenderAtEndOfTick() {
        var siege = cleared();
        var dead = new Participant(first, Siege.Dimension.OVERWORLD, false, false, messages::add);
        var watcher = new Participant(second, Siege.Dimension.OVERWORLD, true, true, otherMessages::add);
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(List.of(dead, watcher)));
        var v = siege.view().orElseThrow();
        var destroyed = new Siege(ZOMBIES, new Siege.View(v.center(), 0, v.wave(), 0, v.stage(), v.defenders(), v.fallen(),
                v.deployed(), v.lastCoreHits(), v.rewards(), v.assets()));
        assertEquals(Siege.Outcome.DEFEAT, destroyed.finishBattle(team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(List.of(dead, team.getLast())));
    }

    @Test
    void timeoutAppliesOneHealthRewardToBothDefenders() {
        var siege = cleared();
        siege.finishBattle(team);
        siege.vote(1, first, WaveRewards.Bonus.HEART, team, i -> 0);
        int remaining = siege.view().orElseThrow().ticksLeft();
        siege.advanceVote(remaining - 1, team, i -> 0);
        assertEquals(Siege.Stage.REWARD, siege.view().orElseThrow().stage());
        siege.advanceVote(1, team, i -> 0);
        siege.advanceVote(remaining, team, i -> 0);
        var rewards = messages.getLast().view().rewards();
        assertEquals(WaveRewards.Bonus.HEART, rewards.last());
        assertEquals(1, rewards.count(WaveRewards.Bonus.HEART));
        assertTrue(rewards.extraHealth() > 0);
        assertEquals(messages, otherMessages);
    }

    @Test
    void noVotesUsesControlledDrawAndDamageOnlyAffectsWaveEnemies() {
        var siege = cleared();
        siege.finishBattle(team);
        var choice = siege.view().orElseThrow();
        siege.advanceVote(choice.ticksLeft(), team, i -> choice.rewards().options().indexOf(WaveRewards.Bonus.DAMAGE));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> new MiningPortals.Platform(new Cell(0, 90, 0), MiningPortalsTest.READY)));
        siege.advance(siege.view().orElseThrow().ticksLeft(), team);
        siege.deploy(ignored -> front);
        assertTrue(siege.damageToEnemy(front, 10) > 10);
        assertEquals(10, siege.damageToEnemy(ordinary, 10));
    }

    @Test
    void anUndeployedReserveCountsEvenWithOneHundredLiveEnemies() {
        var announced = new Wave(48, 1, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 102, Wave.From.SOUTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(new Cell(1, 65, 1), 900, announced));
        siege.advance(announced.preparationTicks(), team);
        var ids = new ArrayList<UUID>();
        siege.deploy(ignored -> {
            ids.add(new UUID(3, ids.size()));
            return ids.getLast();
        });
        assertEquals(100, ids.size());
        for (var id : ids) siege.enemyDied(id, team);
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(2, messages.getLast().view().remaining());
    }

    @Test
    void aTieDrawsOnlyAmongLeaders() {
        var siege = cleared();
        siege.finishBattle(team);
        siege.vote(1, first, WaveRewards.Bonus.CORE, team, i -> 0);
        siege.vote(1, second, WaveRewards.Bonus.DAMAGE, team, choices -> {
            assertEquals(2, choices);
            return 1;
        });
        assertEquals(WaveRewards.Bonus.DAMAGE, messages.getLast().view().rewards().last());
        assertEquals(messages, otherMessages);
    }

    @Test
    void firstModelHasOneHeartTenPercentDamageAndTenPercentCoreHealth() {
        var siege = cleared();
        siege.finishBattle(team);
        siege.vote(1, first, WaveRewards.Bonus.CORE, team, i -> 0);
        siege.vote(1, second, WaveRewards.Bonus.CORE, team, i -> 0);
        assertEquals(1100, siege.view().orElseThrow().maxHealth());

        var rewards = new WaveRewards(java.util.Map.of(WaveRewards.Bonus.HEART, 1, WaveRewards.Bonus.DAMAGE, 1),
                WaveRewards.Bonus.DAMAGE, java.util.Map.of());
        assertEquals(2, rewards.extraHealth());
        assertEquals(1.1, rewards.attackMultiplier(), 0.0001);
    }

    @Test
    void endCreditsAcrossTheNextCountdownDoNotTakeAwayDefenderStatusOrTheReward() {
        var siege = cleared();
        var credits = Participant.online(first, Siege.Dimension.END, false, true, false, () -> fail(), messages::add);
        var online = List.of(credits, team.getLast());
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        siege.vote(1, second, WaveRewards.Bonus.HEART, online, i -> 0);
        siege.advanceVote(siege.view().orElseThrow().ticksLeft(), online, i -> 0);
        var prep = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, prep.stage());
        assertTrue(siege.applyHearts(first, 19, 0, 0, false).isEmpty());
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> new MiningPortals.Platform(new Cell(0, 90, 0), MiningPortalsTest.READY)));
        assertTrue(siege.advance(prep.ticksLeft(), online));
        var next = new Siege(ZOMBIES, siege.view().orElseThrow());
        assertTrue(next.view().orElseThrow().defenders().contains(first));
        var restored = next.applyHearts(first, 19, 0, 0, true).orElseThrow();
        assertEquals(19 + prep.rewards().extraHealth(), restored.health());
        assertTrue(next.applyHearts(ordinary, 19, 0, 0, true).isEmpty());
        assertFalse(Participant.online(second, Siege.Dimension.END, false, false, false, () -> fail(), messages::add).alive());
    }
}
