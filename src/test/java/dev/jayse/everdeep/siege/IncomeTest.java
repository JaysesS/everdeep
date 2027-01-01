package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class IncomeTest {
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);

    @ParameterizedTest
    @CsvSource({"1,16,32,52,340", "2,24,48,78,510", "4,40,80,130,850"})
    void firstModelPaysTheFullBudgetOnceAcrossTenWaves(int players, int first, int fifth, int tenth, int total) {
        var online = new ArrayList<Participant>();
        online.add(one);
        if (players > 1) online.add(two);
        while (online.size() < players) {
            online.add(new Participant(new UUID(1, online.size() + 1), Siege.Dimension.OVERWORLD, true, false, n -> {}));
        }
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, players, core, ZOMBIES)));
        for (int number = 1; number <= 10; number++) {
            if (number > 1) assertTrue(siege.renewMine(Set.of(), List.of(),
                    n -> new MiningPortals.Platform(core, MiningPortalsTest.READY)));
            var start = siege.view().orElseThrow();
            assertEquals(number, start.wave().number());
            assertTrue(siege.advance(start.ticksLeft(), online));
            var arrivals = new ArrayList<UUID>();
            assertTrue(siege.deploy(group -> {
                var id = new UUID(siege.battleId(), arrivals.size());
                arrivals.add(id);
                return id;
            }));
            for (var enemy : arrivals.reversed()) assertTrue(siege.enemyDied(enemy, online));
            assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
            var balance = siege.view().orElseThrow().assets().coins();
            long gain = balance - start.assets().coins();
            if (number == 1) assertEquals(first, gain);
            if (number == 5) assertEquals(fifth, gain);
            if (number == 10) assertEquals(tenth, gain);
            assertEquals(balance, left.getLast().view().assets().coins());
            if (players > 1) assertEquals(left.getLast(), right.getLast());
            for (var player : online) {
                assertTrue(siege.vote(number, player.id(), WaveRewards.Bonus.CORE, online, i -> fail()));
            }
        }
        assertEquals(total, siege.view().orElseThrow().assets().coins());
    }

    @Test
    void firstModelPaysAll102RegularsIncludingReinforcementsOnSoloWave48() {
        var solo = List.of(one);
        var wave = Wave.announce(48, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(siege.advance(wave.preparationTicks(), solo));
        for (int expected : List.of(100, 2)) {
            assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed())));
            var live = siege.view().orElseThrow().enemies();
            assertEquals(expected, live.size());
            for (var id : live) assertTrue(siege.enemyDied(id, solo));
        }
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(solo));
        assertEquals(204, left.getLast().view().assets().coins());
    }

    @Test
    void theLastEnemyDyingWithTheCoreIsPaidOnceButCannotWinTheWave() {
        var enemy = new UUID(2, 1);
        var wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1, wave));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> enemy));
        var blow = new CoreAttack(enemy, 0, 71, 0, part -> true);
        assertTrue(siege.strikeCore(20, List.of(blow), team).containsKey(enemy));
        assertTrue(siege.view().orElseThrow().defeatPending());
        assertTrue(siege.enemyDied(enemy, team, 10));
        assertFalse(siege.enemyDied(enemy, team, 10));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertEquals(10, siege.history().lastEarned());
        assertEquals(0, left.getLast().view().assets().coins());
        assertEquals(left, right);
    }

    @Test
    void deathDuringMaterialPaymentIsRecordedBeforeTheNextPlayerReceivesTheUpdate() {
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 500, wave));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemy = new UUID(2, 1);
        assertTrue(siege.deploy(group -> enemy));
        var token = new UUID(3, 5);
        siege.offerRepair(one, core, token, false).orElseThrow();
        assertEquals(CoreRepair.Result.REPAIRED, siege.repair(one.id(), token, CoreRepair.Payment.IRON,
                payment -> siege.enemyDied(enemy, team), team));
        assertFalse(siege.enemyDied(enemy, team));
        assertTrue(right.getLast().view().assets().coins() > 0);
        assertEquals(right.get(right.size() - 2).view().assets(), right.getLast().view().assets());
        assertEquals(left, right);
    }

    @Test
    void scenario14OneSharedPaymentPerDeathRegardlessOfWhoDealtTheLastBlow() {
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var player = new UUID(2, 1);
        var turret = new UUID(2, 2);
        var lava = new UUID(2, 3);
        var trap = new UUID(2, 4);
        var fall = new UUID(2, 5);
        var arrivals = List.of(player, turret, lava, trap, fall).iterator();
        assertTrue(siege.deploy(group -> arrivals.hasNext() ? arrivals.next() : null));
        assertEquals(0, left.getLast().view().assets().coins());
        assertTrue(siege.enemyDied(player, team, 10));
        assertTrue(siege.enemyDied(turret, team, 10));
        assertTrue(siege.enemyDied(lava, team, 10));
        int notices = left.size();
        assertFalse(siege.enemyDied(new UUID(3, 1), team, 10));
        assertFalse(siege.enemyDied(lava, team, 10));
        assertEquals(notices, left.size());
        assertEquals(30, left.getLast().view().assets().coins());
        assertEquals(30, siege.view().orElseThrow().assets().earned());
        assertEquals(left, right);
        assertTrue(siege.enemyDied(trap, team, 10));
        assertTrue(siege.enemyDied(fall, team, 10));
        assertEquals(50, siege.view().orElseThrow().assets().coins());
        assertEquals(50, siege.view().orElseThrow().assets().earned());
        assertEquals(50, right.getLast().view().assets().coins());
        assertEquals(left, right);
    }
}
