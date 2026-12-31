package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.GolemSignal;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.GolemCombat;
import dev.jayse.everdeep.siege.GolemCombat.Target;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
    private final List<Participant> team = List.of(
            new Participant(first, Siege.Dimension.OVERWORLD, true, false, notice -> {}),
            new Participant(second, Siege.Dimension.OVERWORLD, true, false, notice -> {}));

    private Siege battle(int number) {
        return battle(number, 800, 0);
    }

    private Siege battle(int number, int health, long coins) {
        var wave = Wave.announce(number, team.size(), core, ZOMBIES);
        var siege = new Siege(ZOMBIES, new Siege.View(core, health, wave, wave.preparationTicks(),
                Siege.Stage.PREPARATION, Set.of(), Set.of(), 0, Map.of(), WaveRewards.NONE,
                new BaseAssets(coins, Set.of(), Map.of())));
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> group.enemy() == Wave.Enemy.BREACH_GOLEM ? boss : null));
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
    void allySpendingCoinsDoesNotHideTheNewBalanceFromTheWarnedPlayer() {
        var siege = battle(10, 800, 12);
        var left = new ArrayList<Component>();
        var right = new ArrayList<Component>();
        var alerts = new ArrayList<GolemSignal>();
        var warned = new SiegeDisplay(left::add, chat -> fail(), packet -> fail(), alerts::add);
        var ally = new SiegeDisplay(right::add, chat -> fail(), packet -> fail(), signal -> fail());
        var players = List.of(new Participant(first, Siege.Dimension.OVERWORLD, true, false,
                        notice -> warned.send(siege, team.getFirst(), notice)),
                new Participant(second, Siege.Dimension.OVERWORLD, true, false,
                        notice -> ally.send(siege, team.getLast(), notice)));
        int warn = GolemCombat.PERIOD - GolemCombat.WARNING;
        quiet(siege, 1, warn);
        siege.advanceGolem(boss, warn, () -> List.of(new Target(first, 1, 0, 0, true, true, false, false))).orElseThrow();
        var token = new UUID(4, 2);
        siege.offerRepair(players.getLast(), core, token, false).orElseThrow();
        assertEquals(CoreRepair.Result.REPAIRED, siege.repair(second, token, CoreRepair.Payment.COINS,
                payment -> fail(), players));
        var view = siege.view().orElseThrow();
        assertEquals(2, view.assets().coins());
        assertEquals(850, view.health());
        assertEquals(SiegeMessages.banner(view, first), left.getLast());
        assertEquals(left, right);
        assertEquals(new GolemSignal(GolemSignal.State.WARNING, 850, 2, view.remaining()), alerts.getLast());
        var ordinary = new UUID(2, 2);
        assertTrue(siege.deploy(group -> ordinary));
        assertTrue(siege.enemyDied(ordinary, players));
        assertEquals(view.remaining() - 1, alerts.getLast().remaining());
        assertEquals(left, right);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedPaymentDoesNotReplaceTheAttackWarning(boolean simultaneous) {
        var siege = battle(10, 950, 0);
        var bars = new ArrayList<Component>();
        var alerts = new ArrayList<GolemSignal>();
        var display = new SiegeDisplay(bars::add, chat -> fail(), packet -> fail(), alerts::add);
        var warned = new Participant(first, Siege.Dimension.OVERWORLD, true, false,
                notice -> display.send(siege, team.getFirst(), notice));
        var ally = team.getLast();
        var players = List.of(warned, ally);
        var token = new UUID(4, 1);
        var other = new UUID(4, 2);
        siege.offerRepair(warned, core, token, false).orElseThrow();
        if (simultaneous) siege.offerRepair(ally, core, other, false).orElseThrow();
        int warn = GolemCombat.PERIOD - GolemCombat.WARNING;
        quiet(siege, 1, warn);
        var before = siege.golem().orElseThrow();
        var pulse = siege.advanceGolem(boss, warn, () -> List.of(new Target(first, 1, 0, 0, true, true, false, false),
                new Target(second, 2, 0, 0, true, true, false, false))).orElseThrow();
        assertTrue(GolemPulse.deliver(before, pulse, siege.view().orElseThrow(), first,
                alerts::add, (strength, x, z) -> fail()));
        if (simultaneous) {
            assertEquals(CoreRepair.Result.REPAIRED, siege.repair(second, other, CoreRepair.Payment.IRON,
                    payment -> true, players));
        }
        var result = siege.repair(first, token, CoreRepair.Payment.IRON, payment -> false, players);
        assertEquals(simultaneous ? CoreRepair.Result.FULL : CoreRepair.Result.INSUFFICIENT, result);
        bars.add(CoreRepairs.message(result));
        assertEquals(Component.translatable(simultaneous ? "everdeep.repair.full" : "everdeep.repair.insufficient"), bars.getLast());
        assertEquals(GolemSignal.warning(siege.view().orElseThrow()), alerts.getLast());
        assertEquals(simultaneous ? 1000 : 950, alerts.getLast().health());
    }

    @Test
    void allyRepairKeepsThePersonalWarningVisible() {
        var siege = battle(10);
        int warn = GolemCombat.PERIOD - GolemCombat.WARNING;
        quiet(siege, 1, warn);
        var before = siege.golem().orElseThrow();
        var pulse = siege.advanceGolem(boss, warn, () -> List.of(new Target(first, 1, 0, 0, true, true, false, false))).orElseThrow();
        var bars = new ArrayList<Component>();
        var alerts = new ArrayList<GolemSignal>();
        var display = new SiegeDisplay(bars::add, chat -> fail(), packet -> fail(), alerts::add);
        var warned = new Participant(first, Siege.Dimension.OVERWORLD, true, false,
                notice -> display.send(siege, team.getFirst(), notice));
        var view = siege.view().orElseThrow();
        assertTrue(GolemPulse.deliver(before, pulse, view, first, alerts::add, (strength, x, z) -> fail()));
        assertFalse(GolemPulse.deliver(before, pulse, view, second, message -> fail(), (strength, x, z) -> fail()));
        assertEquals(List.of(GolemSignal.warning(view)), alerts);
        var ally = team.getLast();
        var token = new UUID(4, 2);
        siege.offerRepair(ally, core, token, false).orElseThrow();
        assertEquals(CoreRepair.Result.REPAIRED, siege.repair(second, token, CoreRepair.Payment.IRON,
                payment -> true, List.of(warned, ally)));
        assertEquals(1, bars.size());
        assertEquals(2, alerts.size());
        assertEquals(GolemSignal.warning(siege.view().orElseThrow()), alerts.getLast());
        quiet(siege, warn + 1, GolemCombat.PERIOD);
        var charged = siege.golem().orElseThrow();
        var impact = siege.advanceGolem(boss, GolemCombat.PERIOD,
                () -> List.of(new Target(first, 1, 0, 0, true, true, false, false))).orElseThrow();
        var impulses = new ArrayList<Double>();
        assertTrue(GolemPulse.deliver(charged, impact, siege.view().orElseThrow(), first, alerts::add, (strength, x, z) -> {
            assertTrue(strength > 0);
            assertEquals(0, Math.abs(z));
            impulses.add(x);
        }));
        assertEquals(List.of(-1.0), impulses);
        assertEquals(GolemSignal.IMPACT, alerts.getLast());
        assertFalse(siege.warnedByGolem(first));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void coverOrKillingTheBossClearsTheRestoredWarning(boolean kill) {
        var siege = battle(10);
        int warn = GolemCombat.PERIOD - GolemCombat.WARNING;
        quiet(siege, 1, warn);
        var near = new Target(first, 1, 0, 0, true, true, false, false);
        siege.advanceGolem(boss, warn, () -> List.of(near)).orElseThrow();
        var data = new SiegeData(siege);
        var alerts = new ArrayList<GolemSignal>();
        var display = new SiegeDisplay(bar -> {}, chat -> {}, reward -> fail(), alerts::add);
        var warned = new Participant(first, Siege.Dimension.OVERWORLD, true, false, notice ->
                display.deliver(data, notice, team::getFirst, () -> {}, () -> {}, () -> {}));
        siege.onJoin(warned);
        assertEquals(GolemSignal.warning(siege.view().orElseThrow()), alerts.getLast());
        assertTrue(siege.pauseIfNeeded(List.of()));
        data.onJoin(warned);
        assertEquals(GolemSignal.CLEAR, alerts.getLast());
        assertTrue(siege.resume(first, siege.battleId(), List.of(warned)));
        assertEquals(GolemSignal.warning(siege.view().orElseThrow()), alerts.getLast());
        if (kill) {
            assertTrue(siege.enemyDied(boss, List.of(warned)));
        } else {
            quiet(siege, warn + 1, GolemCombat.PERIOD);
            var before = siege.golem().orElseThrow();
            var covered = new Target(first, 1, 0, 0, false, true, false, false);
            var pulse = siege.advanceGolem(boss, GolemCombat.PERIOD, () -> List.of(covered)).orElseThrow();
            assertFalse(GolemPulse.deliver(before, pulse, siege.view().orElseThrow(), first,
                    alerts::add, (strength, x, z) -> fail()));
        }
        assertEquals(GolemSignal.CLEAR, alerts.getLast());
    }

    @ParameterizedTest
    @ValueSource(longs = {1000, 1198, 1199, 4999})
    void worldClockAtRestartDoesNotChangeTheRemainingCharge(long worldTime) {
        var siege = battle(10);
        for (long tick = 1201 - GolemCombat.PERIOD; tick < 1200; tick++) siege.advanceGolem(boss, tick, List::of);
        assertTrue(siege.pauseIfNeeded(List.of()));
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        var loaded = SiegeData.load(saved, ZOMBIES, worldTime);
        var resumed = loaded.siege();
        team.forEach(loaded::onJoin);
        assertTrue(resumed.resume(first, resumed.battleId(), team));
        assertTrue(resumed.advanceGolem(boss, worldTime + 1, List::of).orElseThrow().impact());
        assertTrue(resumed.advanceGolem(boss, worldTime + 1, List::of).isEmpty());
        assertEquals(0, resumed.golem().orElseThrow().elapsed());
    }

    @Test
    void formatFiveIdentifiesTheGolemOnlyWhenItsEntityReturns() {
        var old = new SiegeData(battle(10)).save(new CompoundTag(), null);
        assertEquals(SiegeData.FORMAT, old.getInt("format"));
        old.putInt("format", 5);
        old.remove("golem");
        old.remove("golemLastTick");
        old.remove("golemElapsed");
        old.remove("golemWarned");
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
        var near = new Target(first, 1, 0, 0, true, true, false, false);
        var overhead = new Target(second, 0, 1, 0, true, true, false, false);
        var guest = new Target(new UUID(1, 3), 0, 0, 1, true, true, false, false);
        var nearby = List.of(near, overhead, guest);
        for (int tick = 1; tick < period; tick++) siege.advanceGolem(boss, tick, () -> nearby);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.advanceGolem(boss, period, () -> fail()).isEmpty());
        var data = new SiegeData(siege);
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var resumed = restored.siege();
        assertEquals(siege.golem(), resumed.golem());
        assertTrue(resumed.paused());
        assertFalse(resumed.warnedByGolem(first));
        team.forEach(restored::onJoin);
        assertTrue(resumed.resume(first, resumed.battleId(), team));
        assertTrue(resumed.warnedByGolem(first));
        int afterPause = period * 7;
        var impact = resumed.advanceGolem(boss, afterPause, () -> nearby).orElseThrow();
        assertTrue(impact.impact());
        assertTrue(impact.impact());
        assertEquals(Set.of(first, second), impact.targets().keySet());
        assertTrue(impact.targets().get(first).x() > 0);
        var vertical = impact.targets().get(second);
        assertEquals(0, vertical.x());
        assertEquals(1, vertical.z());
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
