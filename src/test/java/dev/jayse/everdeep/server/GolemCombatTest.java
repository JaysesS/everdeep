package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.GolemCombat;
import dev.jayse.everdeep.siege.GolemCombat.Target;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
        assertEquals(Component.translatable("everdeep.golem.entry", Component.translatable("everdeep.direction.north"),
                Component.translatable("entity.everdeep.breach_golem"), 1), SiegeMessages.group(wave.groups().getFirst()));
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
        var near = new Target(first, 3, 0, 4, true);
        var above = new Target(second, 3, 1, 4, true);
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
        var near = new Target(first, 1, 0, 0, true);
        var far = new Target(second, 0, 0, GolemCombat.RADIUS + 1, true);
        var ordinary = enemies.getLast();
        quiet(siege, 1, warn);
        assertTrue(siege.advanceGolem(ordinary, warn, () -> fail()).isEmpty());
        var warning = siege.advanceGolem(boss, warn, () -> List.of(near, far)).orElseThrow();
        assertFalse(warning.impact());
        assertEquals(Component.translatable("everdeep.golem.warning"), GolemPulse.message(warning.impact()));
        assertEquals(Set.of(first), warning.targets().keySet());
        quiet(siege, warn + 1, period);
        var sheltered = new Target(first, 1, 0, 0, false);
        var exposed = new Target(second, -1, 0, 0, true);
        var strike = siege.advanceGolem(boss, period, () -> List.of(sheltered, exposed, exposed)).orElseThrow();
        assertTrue(strike.impact());
        assertEquals(Component.translatable("everdeep.golem.pulse"), GolemPulse.message(strike.impact()));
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
                new Target(first, 1, 0, 0, true), new Target(second, -1, 0, 0, true))).orElseThrow();
        assertEquals(Set.of(first, second), warning.targets().keySet());
        quiet(siege, warn + 1, GolemCombat.PERIOD);
        var impact = siege.advanceGolem(boss, GolemCombat.PERIOD, () -> List.of(
                new Target(first, GolemCombat.RADIUS + 0.1, 0, 0, true),
                new Target(second, 0, 0, -GolemCombat.RADIUS - 0.1, true))).orElseThrow();
        assertTrue(impact.impact());
        assertTrue(impact.targets().isEmpty());
    }

    @Test
    void formatFiveIdentifiesTheGolemOnlyWhenItsEntityReturns() {
        var old = new SiegeData(battle(10)).save(new CompoundTag(), null);
        assertEquals(6, old.getInt("format"));
        old.putInt("format", 5);
        old.remove("golem");
        old.remove("golemLastTick");
        old.remove("golemElapsed");
        var loaded = SiegeData.load(old, ZOMBIES).siege();
        assertTrue(loaded.golem().isEmpty());
        loaded.restoreGolem(new GolemCombat(new UUID(9, 9)));
        assertTrue(loaded.golem().isEmpty());
        loaded.restoreGolem(new GolemCombat(boss));
        assertEquals(boss, loaded.golem().orElseThrow().boss());
        quiet(loaded, 1, GolemCombat.PERIOD - GolemCombat.WARNING);
        var before = loaded.golem();
        loaded.restoreGolem(new GolemCombat(boss));
        assertEquals(before, loaded.golem());
    }

    @Test
    void pausedChargeSurvivesRestartAndTheNextImpactExcludesTheFallenAndGuests() {
        var siege = battle(10);
        int period = GolemCombat.PERIOD;
        var near = new Target(first, 1, 0, 0, true);
        var overhead = new Target(second, 0, 1, 0, true);
        var guest = new Target(new UUID(1, 3), 0, 0, 1, true);
        var nearby = List.of(near, overhead, guest);
        for (int tick = 1; tick < period; tick++) siege.advanceGolem(boss, tick, () -> nearby);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.advanceGolem(boss, period, () -> fail()).isEmpty());
        var data = new SiegeData(siege);
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var resumed = restored.siege();
        assertEquals(siege.golem(), resumed.golem());
        assertTrue(resumed.paused());
        team.forEach(restored::onJoin);
        assertTrue(resumed.resume(first, resumed.battleId(), team));
        int afterPause = period * 7;
        var impact = resumed.advanceGolem(boss, afterPause, () -> nearby).orElseThrow();
        assertTrue(impact.impact());
        assertEquals(Set.of(first, second), impact.targets().keySet());
        assertTrue(impact.targets().get(first).x() > 0);
        var vertical = impact.targets().get(second);
        assertEquals(1, Math.hypot(vertical.x(), vertical.z()));
        var loaded = SiegeData.load(restored.save(new CompoundTag(), null), ZOMBIES).siege();
        assertTrue(loaded.advanceGolem(boss, afterPause, () -> fail()).isEmpty());
        int next = afterPause + period;
        for (int tick = afterPause + 1; tick < next; tick++) loaded.advanceGolem(boss, tick, () -> nearby);
        assertTrue(loaded.defenderDied(first));
        assertEquals(Set.of(second), loaded.advanceGolem(boss, next, () -> nearby).orElseThrow().targets().keySet());
        assertTrue(loaded.defenderDied(second));
        assertEquals(Siege.Outcome.DEFEAT, loaded.finishBattle(team));
        assertTrue(loaded.golem().isEmpty());
    }
}
