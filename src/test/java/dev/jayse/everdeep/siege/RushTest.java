package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class RushTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final List<Wave> home = new ArrayList<>();
    private final List<Wave> away = new ArrayList<>();
    private final List<Participant> team = List.of(
            player(1, Siege.Dimension.OVERWORLD, home), player(2, Siege.Dimension.END, away));

    private Participant player(int id, Siege.Dimension world, List<Wave> announcements) {
        return new Participant(new UUID(5, id), world, true, false, notice -> {
            if (notice.announcement()) announcements.add(notice.view().wave());
        });
    }

    private Siege announce(int number, IntUnaryOperator event) {
        var planner = new Wave.Planner(n -> 0, p -> p, (x, z) -> true, p -> null, event);
        var previous = Wave.announce(number - 1, 2, core, ZOMBIES);
        var voter = team.getFirst().id();
        var reward = new Siege.View(core, 1000, previous, 20, Siege.Stage.REWARD, Set.of(voter),
                Set.of(), previous.count(), Map.of(), WaveRewards.NONE, BaseAssets.EMPTY);
        var siege = new Siege(planner, reward, number);
        assertTrue(siege.vote(number - 1, voter, WaveRewards.Bonus.CORE, team, n -> fail()));
        assertEquals(1, home.size());
        assertEquals(home, away);
        assertEquals(number, home.getFirst().number());
        return siege;
    }

    @ParameterizedTest
    @CsvSource({"2,0,20", "2,1,0", "2,2,0", "2,3,0"})
    void firstModelSelectsOneOutcomeOfFourForTwentyPercent(int number, int draw, int percent) {
        var rolls = new AtomicInteger();
        announce(number, bound -> {
            assertEquals(4, bound);
            rolls.incrementAndGet();
            return draw;
        });
        assertEquals(1, rolls.get());
        assertEquals(percent, home.getFirst().rushPercent());
    }

    @ParameterizedTest
    @CsvSource({"4,true", "5,false", "10,false", "11,true", "15,false", "20,false"})
    void aWinningDrawIsOnlyUsedForAnOrdinaryWave(int number, boolean allowed) {
        var rolls = new AtomicInteger();
        var siege = announce(number, n -> {
            rolls.incrementAndGet();
            return 0;
        });
        var wave = home.getFirst();
        assertEquals(allowed, wave.rushPercent() > 0);
        siege.onJoin(team.getFirst());
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(List.of(wave, wave, wave), home);
        assertEquals(List.of(wave, wave), away);
        assertEquals(allowed ? 1 : 0, rolls.get());
    }

    @Test
    void theBonusExpiresAfterTheWaveEvenWithTheSameRoster() {
        var event = new AtomicInteger();
        var siege = announce(2, n -> event.getAndIncrement());
        var second = home.getFirst();
        assertTrue(second.rushPercent() > 0);
        assertTrue(siege.advance(second.preparationTicks(), team));
        var index = new AtomicInteger();
        assertTrue(siege.deploy(group -> new UUID(6, index.incrementAndGet())));
        for (var enemy : siege.view().orElseThrow().enemies()) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        for (var member : team) assertTrue(siege.vote(2, member.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        var third = home.getLast();
        assertEquals(3, third.number());
        assertEquals(0, third.rushPercent());
        assertEquals(2, event.get());
        assertEquals(home, away);
    }
}
