package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class DefeatTest {
    private final UUID one = new UUID(1, 1);
    private final UUID two = new UUID(2, 1);
    private final UUID enemy = new UUID(3, 1);
    private final Cell center = new Cell(10, 75, -2);
    private final List<Participant.Notice> mine = new ArrayList<>();
    private final List<Participant.Notice> theirs = new ArrayList<>();
    private final Participant builder = new Participant(one, Siege.Dimension.OVERWORLD, true, false, mine::add);
    private final Participant miner = new Participant(two, Siege.Dimension.MINING, true, false, theirs::add);
    private final List<Participant> both = List.of(builder, miner);

    private Siege battle(List<Participant> members, double health, int size) {
        var wave = new Wave(1, members.size(), List.of(new Wave.Group(Wave.Enemy.ZOMBIE, size, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, health, wave));
        assertTrue(siege.advance(wave.preparationTicks(), members));
        var available = List.of(enemy).iterator();
        siege.deploy(group -> available.hasNext() ? available.next() : null);
        return siege;
    }

    private void assertLostOnce(Siege siege, List<Participant> players) {
        var removed = new ArrayList<Cell>();
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(players, removed::add, pos -> assertEquals(center, pos)));
        assertEquals(9, removed.size());
        assertEquals(9, removed.stream().distinct().count());
        assertTrue(removed.contains(center));
        assertTrue(removed.contains(new Cell(9, 75, -3)));
        assertTrue(removed.contains(new Cell(11, 75, -1)));
        assertTrue(siege.view().isEmpty());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(players));
        assertFalse(siege.deploy(group -> fail("No reinforcements")));
        assertFalse(siege.defenderDied(one));
        assertFalse(siege.enemyDied(enemy, players));
        assertFalse(siege.advance(100000, players));
        assertTrue(siege.activeArea(players).isEmpty());
        assertEquals(Siege.Stage.DEFEAT, mine.getLast().view().stage());
        assertTrue(mine.getLast().announcement());
        assertEquals(1, mine.stream().filter(n -> n.view().stage() == Siege.Stage.DEFEAT).count());
        assertFalse(mine.stream().anyMatch(n -> n.view().stage() == Siege.Stage.REWARD));
        assertTrue(siege.canRemoveOrMove(center));
        if (players.size() == 2) assertEquals(mine, theirs);
    }

    @Test
    void loneDeathDestroysEvenAFullCoreAndStopsTheReserve() {
        var solo = List.of(builder);
        var siege = battle(solo, 1000, 2);
        assertEquals(1, siege.view().orElseThrow().deployed());
        assertEquals(2, siege.view().orElseThrow().remaining());
        assertTrue(siege.defenderDied(one));
        assertFalse(siege.deploy(group -> fail("No more enemies after death")));
        assertLostOnce(siege, solo);
    }

    @Test
    void anObserverAndAReconnectedDeadPlayerCannotKeepTheBattleGoing() {
        var siege = battle(both, 950, 1);
        assertTrue(siege.defenderDied(one));
        assertFalse(siege.defenderDied(one));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(List.of(builder)));
        siege = new Siege(ZOMBIES, siege.view().orElseThrow());
        assertTrue(siege.defenderDied(two));
        var observer = new Participant(one, Siege.Dimension.OVERWORLD, true, true, mine::add);
        assertLostOnce(siege, List.of(observer, miner));
    }

    @Test
    void fatalCoreHitPrecedesPaymentAndAlsoWinsTheRaceWithTeamDeath() {
        for (boolean simultaneous : List.of(false, true)) {
            mine.clear();
            theirs.clear();
            var siege = battle(both, 0.5, 2);
            var attack = new CoreAttack(enemy, 10.5, 76.5, -1.5, part -> true);
            var payments = new AtomicInteger();
            siege.strikeCore(20, List.of(attack), both, payments::incrementAndGet);
            assertEquals(0, payments.get());
            assertEquals(0, siege.view().orElseThrow().health());
            if (simultaneous) {
                siege.defenderDied(one);
                siege.defenderDied(two);
            }
            assertLostOnce(siege, both);
        }
    }

    @Test
    void nonFatalHitIsVisibleBeforeTheRepairRuns() {
        var siege = battle(both, 850, 1);
        var attack = new CoreAttack(enemy, 10.5, 76.5, -1.5, part -> true);
        var payments = new AtomicInteger();
        siege.strikeCore(20, List.of(attack), both, () -> {
            assertTrue(siege.view().orElseThrow().health() < 850);
            payments.incrementAndGet();
        });
        assertEquals(1, payments.get());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(both));
    }

    @Test
    void lastWaveEnemyAndLastDefenderDieTogetherInEitherOrder() {
        for (boolean enemyFirst : List.of(false, true)) {
            mine.clear();
            var solo = List.of(builder);
            var siege = battle(solo, 800, 1);
            if (enemyFirst) siege.enemyDied(enemy, solo);
            siege.defenderDied(one);
            if (!enemyFirst) siege.enemyDied(enemy, solo);
            assertLostOnce(siege, solo);
        }
    }

    @Test
    void noLossDuringPreparationOrWhenTheSurvivorIsOffline() {
        var wave = Wave.announce(1, 2, center, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 900, wave));
        assertFalse(siege.defenderDied(one));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(both));
        assertTrue(siege.advance(wave.preparationTicks(), both));
        siege.defenderDied(one);
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(List.of(builder)));
        assertEquals(Siege.Stage.BATTLE, siege.view().orElseThrow().stage());
    }

    @Test
    void bothOutcomesCancelWaveAttacksButLeaveOrdinaryProjectilesAlone() {
        for (var outcome : List.of(Siege.Outcome.VICTORY, Siege.Outcome.DEFEAT)) {
            var siege = battle(both, 1000, 1);
            long marked = siege.battleId();
            long vanilla = 0;
            assertFalse(siege.expired(marked));
            var projectiles = new ArrayList<>(List.of(marked, vanilla, marked));
            var removed = new ArrayList<Cell>();
            if (outcome == Siege.Outcome.VICTORY) siege.enemyDied(enemy, both);
            else {
                siege.defenderDied(one);
                siege.defenderDied(two);
            }
            assertEquals(outcome, siege.finishBattle(both, removed::add, pos -> assertEquals(Siege.Outcome.DEFEAT, outcome)));
            projectiles.removeIf(siege::expired);
            assertEquals(List.of(vanilla), projectiles);
            assertEquals(outcome == Siege.Outcome.DEFEAT ? 9 : 0, removed.size());
            assertTrue(siege.strikeCore(60, List.of(new CoreAttack(enemy, 10, 76, -2, p -> true)), both).isEmpty());
            assertFalse(siege.deploy(group -> fail("Ended")));
        }
    }
}
