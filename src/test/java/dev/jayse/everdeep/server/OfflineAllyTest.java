package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class OfflineAllyTest {
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant ally = new Participant(new UUID(2, 1), Siege.Dimension.END, true, false, left::add);
    private final Participant builder = new Participant(new UUID(2, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final Participant observer = new Participant(builder.id(), builder.dimension(), true, true, right::add);
    private final UUID enemy = new UUID(3, 5);
    private final Cell core = new Cell(1, 68, 0);

    private SiegeData leaveBattle() {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var target = new Siege.Target(core, new Cell(1, 67, 0));
        var team = List.of(builder, ally);
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target,
                new Siege.Site() {
                    public boolean freeAndSupported(Cell part) { return true; }
                    public boolean install(List<Cell> parts) { return true; }
                }, team));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        var one = List.of(enemy).iterator();
        assertTrue(siege.deploy(group -> one.hasNext() ? one.next() : null));
        assertFalse(siege.disconnected(ally, List.of(builder)));
        return data;
    }

    @Test
    void aReconnectedObserverWaitsForTheLivingAllyToResumeTheSavedBattle() {
        var data = leaveBattle();
        var siege = data.siege();
        assertTrue(siege.defenderDied(builder));
        assertTrue(siege.pauseAfterCombat(List.of(observer), () -> {}));
        assertTrue(right.getLast().paused());
        var battle = right.getLast().view();
        assertTrue(battle.livingDefender(ally.id()));
        assertEquals(Siege.Admission.OBSERVER, battle.admission(builder.id()));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(List.of(observer)));
        siege.disconnected(observer, List.of());
        var saved = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var resumed = saved.siege();
        left.clear();
        right.clear();
        saved.onJoin(observer);
        assertTrue(right.getFirst().paused());
        assertEquals(battle, right.getFirst().view());
        assertFalse(resumed.canResume(observer));
        assertFalse(resumed.canResume(builder));
        assertNull(SiegePause.control(resumed, observer).getStyle().getClickEvent());
        var overlay = SiegePause.overlay(Component.literal("Wave 1"), resumed, observer);
        var hint = assertInstanceOf(TranslatableContents.class, overlay.getContents()).getArgs()[1];
        assertEquals(SiegePause.control(resumed, observer), hint);
        assertEquals("everdeep.pause.await_defender",
                assertInstanceOf(TranslatableContents.class, SiegePause.control(resumed, observer).getContents()).getKey());
        assertFalse(resumed.resume(observer.id(), resumed.battleId(), List.of(observer)));
        assertTrue(left.isEmpty());
        saved.onJoin(ally);
        assertTrue(left.getLast().paused());
        assertEquals(Siege.Admission.DEFENDER, left.getLast().view().admission(ally.id()));
        assertTrue(resumed.canResume(ally));
        assertNotNull(SiegePause.control(resumed, ally).getStyle().getClickEvent());
        var both = List.of(observer, ally);
        assertTrue(resumed.resume(ally.id(), resumed.battleId(), both));
        assertFalse(resumed.resume(ally.id(), resumed.battleId(), both));
        assertFalse(resumed.canResume(ally));
        assertEquals(left.getLast(), right.getLast());
        assertFalse(right.getLast().paused());
        assertTrue(right.getLast().view().watchOnly(observer.id()));
        assertEquals(battle, left.getLast().view());
        assertTrue(resumed.enemyDied(enemy, both));
        assertEquals(0, resumed.history().defeats());
    }

    private Siege battleWithOneHitLeft() {
        var wave = new Wave(4, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 0.5, wave));
        assertTrue(siege.advance(wave.preparationTicks(), List.of(ally, builder)));
        assertTrue(siege.deploy(group -> enemy));
        assertFalse(siege.disconnected(ally, List.of(builder)));
        return siege;
    }

    @Test
    void logoutDuringTheLastDeathCannotCancelTheLethalHit() {
        var siege = battleWithOneHitLeft();
        assertTrue(siege.defenderDied(builder));
        assertFalse(siege.disconnected(observer, List.of()));
        var hit = new CoreAttack(enemy, 1.5, 69, 0.5, p -> true);
        assertFalse(siege.pauseAfterCombat(List.of(),
                () -> assertFalse(siege.strikeCore(CoreAttack.INTERVAL, List.of(hit), List.of()).isEmpty())));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of()));
        assertEquals(1, siege.history().defeats());
        assertFalse(siege.paused());
    }

    @Test
    void anAllyRejoiningDuringTheLastDeathMustStillResumeManually() {
        var siege = leaveBattle().siege();
        assertTrue(siege.defenderDied(builder));
        left.clear();
        siege.onJoin(ally);
        assertTrue(left.isEmpty(), "wait for the outcome of the last hit before announcing the battle");
        var both = List.of(observer, ally);
        assertFalse(siege.deploy(group -> fail("no reinforcements while resolving the fall")));
        assertTrue(siege.pauseAfterCombat(both, () -> {}));
        assertTrue(left.getLast().paused());
        assertTrue(right.getLast().paused());
        assertFalse(siege.deploy(group -> fail("manual resume required")));
        assertFalse(siege.canResume(observer));
        assertTrue(siege.resume(ally.id(), siege.battleId(), both));
    }

    @Test
    void resumeRestoresWhoIsMissingWithoutCountingAnEarlierReturnTwice() {
        var data = leaveBattle();
        assertTrue(data.siege().pauseIfNeeded(List.of()));
        var siege = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege();
        assertTrue(siege.resume(builder.id(), siege.battleId(), List.of(builder)));
        assertTrue(siege.defenderDied(builder));
        assertFalse(siege.disconnected(observer, List.of()));
        siege.onJoin(ally);
        assertTrue(siege.pauseAfterCombat(List.of(ally), () -> {}));
        assertTrue(siege.resume(ally.id(), siege.battleId(), List.of(ally)));

        var second = leaveBattle().siege();
        second.onJoin(ally);
        assertTrue(second.defenderDied(builder));
        assertFalse(second.pauseAfterCombat(List.of(observer, ally), () -> fail("living defender is present")));
        assertFalse(second.paused());
    }

    @Test
    void aSurvivingCoreKeepsTheLastHitAcrossPauseAndReload() {
        var data = leaveBattle();
        var siege = data.siege();
        assertFalse(siege.pauseAfterCombat(List.of(builder), () -> fail("defender still fighting")));
        assertTrue(siege.defenderDied(builder));
        var watching = List.of(observer);
        var attacks = List.of(new CoreAttack(enemy, builder.id(), 1.5, 69, 0.5, p -> true));
        var before = siege.view().orElseThrow();
        long tick = CoreAttack.INTERVAL;
        assertTrue(siege.pauseAfterCombat(watching,
                () -> assertEquals(1, siege.strikeCore(tick, attacks, watching).size())));
        assertTrue(right.getLast().paused());
        var paused = right.getLast().view();
        assertTrue(paused.health() > 0 && paused.health() < before.health());
        assertEquals(1, paused.deployed());
        assertFalse(siege.pauseAfterCombat(watching, () -> fail("already paused")));
        assertFalse(siege.deploy(group -> fail("no reinforcements on pause")));
        assertTrue(siege.strikeCore(tick + CoreAttack.INTERVAL, attacks, watching).isEmpty());

        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege();
        assertEquals(paused, restored.view().orElseThrow());
        var present = List.of(ally, observer);
        assertFalse(restored.pauseAfterCombat(present, () -> fail("waiting for manual resume")));
        assertTrue(restored.resume(ally.id(), restored.battleId(), present));
        assertTrue(restored.strikeCore(tick, attacks, present).isEmpty());
        assertEquals(paused.health(), restored.view().orElseThrow().health());
        assertEquals(1, restored.strikeCore(tick + CoreAttack.INTERVAL, attacks, present).size());
        assertTrue(restored.view().orElseThrow().health() < paused.health());
        assertEquals(0, restored.history().defeats());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void losingTheCoreInTheSameTickAlwaysEndsTheBattleOnce(boolean deathFirst) {
        var siege = battleWithOneHitLeft();
        var hit = new CoreAttack(enemy, 1.5, 69, 0.5, p -> true);
        Runnable impact = () -> assertFalse(siege.strikeCore(CoreAttack.INTERVAL, List.of(hit), List.of(builder)).isEmpty());
        if (!deathFirst) impact.run();
        assertTrue(siege.defenderDied(builder));
        assertFalse(siege.pauseAfterCombat(List.of(observer), deathFirst ? impact : () -> fail("already lost")));
        assertFalse(siege.pauseIfNeeded(List.of(observer)));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(observer)));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(List.of(observer)));
        siege.onJoin(ally);
        assertTrue(right.getLast().announcement());
        assertTrue(left.getLast().announcement());
        assertEquals(new Participant.Notice(right.getLast().view(), Participant.Event.DEFEAT_RECAP), left.getLast());
        assertEquals(Siege.Stage.DEFEAT, left.getLast().view().stage());
        assertEquals(1, siege.history().defeats());
    }
}
