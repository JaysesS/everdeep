package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.GolemCombat.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class GolemCombatTest {
    private final Cell core = new Cell(0, 70, 0);
    private final UUID first = new UUID(1, 1);
    private final UUID second = new UUID(1, 2);
    private final UUID boss = new UUID(2, 1);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(first, Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(second, Siege.Dimension.OVERWORLD, true, false, right::add));
    private final List<UUID> enemies = new ArrayList<>();

    private Siege battle(int number) {
        var wave = Wave.announce(number, team.size(), core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertEquals(wave, left.getLast().view().wave());
        assertEquals(left, right);
        var portals = new ArrayList<Cell>();
        assertTrue(siege.deploy(portals::add, (group, feet) -> {
            if (enemies.isEmpty()) {
                assertEquals(wave.groups().getFirst(), group);
                assertEquals(Wave.Enemy.BREACH_GOLEM, group.enemy());
                assertEquals(wave.portal(), feet);
            }
            var id = new UUID(2, enemies.size() + 1);
            enemies.add(id);
            return id;
        }));
        assertEquals(List.of(wave.portal()), portals);
        assertTrue(portals.getFirst().z() < core.z());
        assertEquals(boss, siege.golem().orElseThrow().boss());
        return siege;
    }

    private void quiet(Siege siege, int from, int until) {
        for (int tick = from; tick < until; tick++) {
            assertTrue(siege.advanceGolem(boss, tick, List::of).isEmpty());
        }
    }

    @Test
    void firstModelMatchesTheTenSecondReferenceWithOneSecondOfWarning() {
        var siege = battle(10);
        assertEquals(4 * 20, GolemCombat.HEALTH);
        quiet(siege, 1, 180);
        var near = new Target(first, 3, 0, 4, true, true, false, false);
        var above = new Target(second, 3, 1, 4, true, true, false, false);
        var warning = siege.advanceGolem(boss, 180, () -> List.of(near, above)).orElseThrow();
        assertFalse(warning.impact());
        assertEquals(Set.of(first), warning.targets().keySet());
        quiet(siege, 181, 200);
        var hit = siege.advanceGolem(boss, 200, () -> List.of(near, above)).orElseThrow();
        assertTrue(hit.impact());
        assertEquals(Set.of(first), hit.targets().keySet());
        assertEquals(1.2, hit.targets().get(first).strength());
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 20})
    void coverStopsTheImpactAndOnlyTheLivingGolemCanStrike(int number) {
        var siege = battle(number);
        int period = GolemCombat.PERIOD;
        int warn = period - GolemCombat.WARNING;
        var near = new Target(first, 1, 0, 0, true, true, false, false);
        var far = new Target(second, 0, 0, GolemCombat.RADIUS + 1, true, true, false, false);
        var ordinary = enemies.getLast();
        quiet(siege, 1, warn);
        assertTrue(siege.advanceGolem(ordinary, warn, () -> fail()).isEmpty());
        var warning = siege.advanceGolem(boss, warn, () -> List.of(near, far)).orElseThrow();
        assertFalse(warning.impact());
        assertEquals(Set.of(first), warning.targets().keySet());
        quiet(siege, warn + 1, period);
        var sheltered = new Target(first, 1, 0, 0, false, true, false, false);
        var exposed = new Target(second, -1, 0, 0, true, true, false, false);
        var strike = siege.advanceGolem(boss, period, () -> List.of(sheltered, exposed, exposed)).orElseThrow();
        assertTrue(strike.impact());
        assertEquals(Set.of(second), strike.targets().keySet());
        assertTrue(strike.targets().get(second).x() < 0);
        assertEquals(0, strike.targets().get(second).z());
        assertTrue(siege.advanceGolem(boss, period, () -> fail()).isEmpty());
        assertTrue(siege.enemyDied(boss, team));
        assertTrue(siege.golem().isEmpty());
        assertFalse(siege.enemyDied(boss, team));
        quiet(siege, period + 1, period * 2 + 1);
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertTrue(siege.view().orElseThrow().enemies().contains(ordinary));
        assertEquals(enemies.size() - 1, left.getLast().view().remaining());
        assertEquals(left, right);
        for (var enemy : enemies.subList(1, enemies.size())) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
    }

    @Test
    void runningOutOfRangeBeforeImpactProtectsBothPlayers() {
        var siege = battle(20);
        int warn = GolemCombat.PERIOD - GolemCombat.WARNING;
        quiet(siege, 1, warn);
        var warning = siege.advanceGolem(boss, warn, () -> List.of(
                new Target(first, 1, 0, 0, true, true, false, false), new Target(second, -1, 0, 0, true, true, false, false))).orElseThrow();
        assertEquals(Set.of(first, second), warning.targets().keySet());
        quiet(siege, warn + 1, GolemCombat.PERIOD);
        var impact = siege.advanceGolem(boss, GolemCombat.PERIOD, () -> List.of(
                new Target(first, GolemCombat.RADIUS + 0.1, 0, 0, true, true, false, false),
                new Target(second, 0, 0, -GolemCombat.RADIUS - 0.1, true, true, false, false))).orElseThrow();
        assertTrue(impact.impact());
        assertTrue(impact.targets().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"false,false,false", "true,true,false", "true,false,true"})
    void onlyLivingPlayersInCombatCanBeHitEvenAfterAChangeOfMode(boolean alive, boolean spectator, boolean creative) {
        var siege = battle(10);
        int warn = GolemCombat.PERIOD - GolemCombat.WARNING;
        quiet(siege, 1, warn);
        var warning = siege.advanceGolem(boss, warn, () -> List.of(
                new Target(first, 1, 0, 0, true, true, false, false),
                new Target(second, 1, 0, 0, true, alive, spectator, creative))).orElseThrow();
        assertEquals(Set.of(first), warning.targets().keySet());
        assertTrue(siege.warnedByGolem(first));
        assertFalse(siege.warnedByGolem(second));
        quiet(siege, warn + 1, GolemCombat.PERIOD);
        var impact = siege.advanceGolem(boss, GolemCombat.PERIOD, () -> List.of(
                new Target(first, 1, 0, 0, true, alive, spectator, creative),
                new Target(second, 1, 0, 0, true, true, false, false))).orElseThrow();
        assertEquals(Set.of(second), impact.targets().keySet());
        assertFalse(siege.warnedByGolem(first));
    }
}
