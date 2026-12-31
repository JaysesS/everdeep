package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity.RemovalReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.dryGround;
import static org.junit.jupiter.api.Assertions.*;

class ResumeReserveTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final List<Participant.Notice> notices = new ArrayList<>();
    private final Participant player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, notices::add);
    private final List<Participant> solo = List.of(player);
    private final List<UUID> arrivals = new ArrayList<>();
    private final AtomicBoolean loaded = new AtomicBoolean(true);

    private SiegeData battle(int number) {
        var wave = Wave.announce(number, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(siege.advance(wave.preparationTicks(), solo));
        assertTrue(siege.deploy(this::enter));
        return new SiegeData(siege);
    }

    private UUID enter(Wave.Group group) {
        var id = new UUID(2, arrivals.size() + 1);
        arrivals.add(id);
        return id;
    }

    private SiegeData reload(SiegeData data) {
        var tag = data.save(new CompoundTag(), null);
        return SiegeData.load(tag, dryGround(n -> fail("roster redraw"), p -> p, (x, z) -> loaded.get()));
    }

    private CompoundTag wounded(UUID enemy) {
        var state = new CompoundTag();
        state.putString("id", "minecraft:zombie");
        state.putUUID("UUID", enemy);
        state.putFloat("Health", 3.5F);
        var equipment = new CompoundTag();
        equipment.putString("id", "minecraft:iron_helmet");
        state.put("equipment", equipment);
        return state;
    }

    @ParameterizedTest
    @EnumSource(value = RemovalReason.class, names = {"UNLOADED_TO_CHUNK", "UNLOADED_WITH_PLAYER", "CHANGED_DIMENSION"})
    void unloadingAndTravelDoNotRequestACopyOrSubtractAnEnemy(RemovalReason reason) {
        var data = battle(1);
        var enemy = arrivals.getFirst();
        assertFalse(data.missing.removed(data.siege(), data.siege().battleId(), enemy, reason, () -> fail()));
        var restored = reload(data);
        assertFalse(restored.missing.recover(restored.siege(), (id, tag) -> fail()));
        assertEquals(8, restored.siege().view().orElseThrow().remaining());
        assertEquals(0, restored.siege().view().orElseThrow().assets().coins());
        assertTrue(restored.siege().enemyDied(enemy, solo));
        assertEquals(7, notices.getLast().view().remaining());
    }

    @Test
    void aConfirmedDisappearanceKeepsTheLastEnemyUntilItReallyDies() {
        var data = battle(1);
        var siege = data.siege();
        var last = arrivals.getLast();
        for (var enemy : arrivals) if (!last.equals(enemy)) assertTrue(siege.enemyDied(enemy, solo));
        var before = siege.view().orElseThrow();
        var state = wounded(last);
        assertTrue(data.missing.removed(siege, siege.battleId(), last, RemovalReason.DISCARDED, () -> state));
        assertFalse(data.missing.removed(siege, siege.battleId(), last, RemovalReason.DISCARDED, () -> fail()));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(solo));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var paused = reload(data);
        paused.onJoin(player);
        assertEquals(1, notices.getLast().view().remaining());
        assertFalse(paused.missing.recover(paused.siege(), (id, tag) -> fail()));
        assertTrue(paused.siege().resume(player.id(), siege.battleId(), solo));
        assertFalse(paused.missing.recover(paused.siege(), (id, tag) -> {
            tag.putFloat("Health", 20);
            return false;
        }));
        var retry = reload(paused);
        var restored = retry.siege();
        assertEquals(before, restored.view().orElseThrow());
        assertTrue(retry.missing.recover(restored, (id, tag) -> {
            assertEquals(last, id);
            assertEquals(wounded(last), tag);
            return true;
        }));
        assertEquals(before, restored.view().orElseThrow());
        assertEquals(0, before.assets().coins());
        assertFalse(restored.deploy(group -> fail()));
        var after = reload(retry);
        assertFalse(after.missing.recover(after.siege(), (id, tag) -> fail()));
        assertTrue(after.siege().enemyDied(last, solo));
        assertFalse(after.siege().enemyDied(last, solo));
        assertEquals(Siege.Outcome.VICTORY, after.siege().finishBattle(solo));
        assertEquals(Siege.Stage.REWARD, notices.getLast().view().stage());
    }

    @Test
    void aReentrantRecoveryCannotCreateTwoCopiesOfTheSameEnemy() {
        var data = battle(1);
        var siege = data.siege();
        var enemy = arrivals.getFirst();
        assertTrue(data.missing.removed(siege, siege.battleId(), enemy, RemovalReason.DISCARDED, () -> wounded(enemy)));
        assertTrue(data.missing.recover(siege, (id, tag) -> {
            assertFalse(data.missing.recover(siege, (other, copy) -> fail()));
            return true;
        }));
        assertFalse(data.missing.recover(siege, (id, tag) -> fail()));
    }

    @Test
    void theGolemKeepsItsStrikeDelayAndPulseAtTheLiveLimit() {
        var data = battle(60);
        var siege = data.siege();
        var boss = arrivals.getFirst();
        var blow = new CoreAttack(boss, core.x(), core.y(), core.z(), part -> true);
        assertTrue(siege.strikeCore(100, List.of(blow), solo).containsKey(boss));
        siege.advanceGolem(boss, 100, List::of);
        var pulse = siege.golem().orElseThrow();
        assertEquals(1, pulse.elapsed());
        var state = wounded(boss);
        state.putString("id", "everdeep:breach_golem");
        assertTrue(data.missing.removed(siege, siege.battleId(), boss, RemovalReason.DISCARDED, () -> state));
        var saved = data.save(new CompoundTag(), null);
        assertEquals(8, saved.getInt("format"));
        var restored = SiegeData.load(saved, ZOMBIES);
        var after = restored.siege();
        assertFalse(after.deploy(group -> fail()));
        assertTrue(restored.missing.recover(after, (id, tag) -> {
            assertEquals(state, tag);
            return true;
        }));
        assertEquals(pulse, after.golem().orElseThrow());
        assertTrue(after.strikeCore(101, List.of(blow), solo).isEmpty());
        assertTrue(after.strikeCore(120, List.of(blow), solo).containsKey(boss));
        assertEquals(119, after.view().orElseThrow().remaining());
        assertEquals(100, after.view().orElseThrow().enemies().size());
    }

    @Test
    void anUnrelatedMobADeadEnemyOrADefeatedBattleCannotReturn() {
        var data = battle(1);
        var siege = data.siege();
        var id = arrivals.getFirst();
        long battle = siege.battleId();
        assertFalse(data.missing.removed(siege, battle, new UUID(3, 1), RemovalReason.DISCARDED, () -> fail()));
        assertFalse(data.missing.removed(siege, battle + 1, id, RemovalReason.DISCARDED, () -> fail()));
        assertTrue(siege.enemyDied(id, solo));
        assertFalse(data.missing.removed(siege, battle, id, RemovalReason.KILLED, () -> fail()));
        var other = arrivals.getLast();
        assertTrue(data.missing.removed(siege, battle, other, RemovalReason.DISCARDED, () -> wounded(other)));
        assertTrue(siege.defenderDied(player));
        assertFalse(data.missing.recover(siege, (enemy, tag) -> fail()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(solo));
        var saved = reload(data);
        assertFalse(saved.missing.recover(saved.siege(), (enemy, tag) -> fail()));
    }

    @Test
    void olderChunkDataCannotBringBackTheDefeatedEnemyWhenTheSlotIsFilled() {
        var data = battle(48);
        var id = arrivals.getFirst();
        assertTrue(data.siege().enemyDied(id, solo));
        assertTrue(data.siege().pauseIfNeeded(List.of()));
        var saved = reload(data);
        var discarded = new ArrayList<String>();
        var loadedMobs = new BattleEntities<String>(discarded::add);
        long battle = saved.siege().battleId();
        assertFalse(loadedMobs.joinSavedEnemy("dead", battle, id, saved));
        assertTrue(loadedMobs.joinSavedEnemy("alive", battle, arrivals.getLast(), saved));
        assertEquals(List.of("dead"), discarded);
        assertEquals(List.of("alive"), loadedMobs.loaded());
        assertTrue(saved.siege().resume(player.id(), battle, solo));
        assertTrue(saved.siege().deploy(this::enter));
        assertEquals(100, saved.siege().view().orElseThrow().enemies().size());
        assertEquals(101, saved.siege().view().orElseThrow().remaining());
    }

    @Test
    void aStaleCopyFromDiskCannotReplaceTheLastWoundedState() {
        var data = battle(1);
        var enemy = arrivals.getFirst();
        long battle = data.siege().battleId();
        assertTrue(data.missing.removed(data.siege(), battle, enemy, RemovalReason.DISCARDED, () -> wounded(enemy)));
        var saved = reload(data);
        var discarded = new ArrayList<String>();
        var loadedMobs = new BattleEntities<String>(discarded::add);
        assertFalse(loadedMobs.joinSavedEnemy("unhurt", battle, enemy, saved));
        assertEquals(List.of("unhurt"), discarded);
        assertTrue(saved.missing.recover(saved.siege(), (id, tag) -> {
            assertEquals(wounded(enemy), tag);
            return loadedMobs.join("wounded", battle, saved.siege());
        }));
        assertEquals(List.of("wounded"), loadedMobs.loaded());
        assertEquals(8, saved.siege().view().orElseThrow().remaining());
    }

    @Test
    void waitingAndDefendingPlayersSeeTheSameLastEnemyAcrossRecovery() {
        var data = battle(1);
        var updates = new ArrayList<Participant.Notice>();
        var waiting = new Participant(new UUID(1, 2), Siege.Dimension.END, true, false, updates::add);
        var both = List.of(player, waiting);
        var last = arrivals.getLast();
        for (var enemy : arrivals) if (!last.equals(enemy)) assertTrue(data.siege().enemyDied(enemy, both));
        assertTrue(data.missing.removed(data.siege(), data.siege().battleId(), last, RemovalReason.DISCARDED,
                () -> wounded(last)));
        assertTrue(data.siege().pauseIfNeeded(List.of(waiting)));
        var saved = reload(data);
        both.forEach(saved::onJoin);
        assertEquals(notices.getLast(), updates.getLast());
        assertEquals(1, notices.getLast().view().remaining());
        assertTrue(saved.siege().resume(player.id(), saved.siege().battleId(), both));
        assertTrue(saved.missing.recover(saved.siege(), (id, tag) -> id.equals(last)));
        both.forEach(saved::onJoin);
        assertEquals(notices.getLast(), updates.getLast());
        assertEquals(1, updates.getLast().view().remaining());
        assertEquals(Siege.Admission.WAITING, updates.getLast().view().admission(waiting.id()));
        assertEquals(Siege.Admission.DEFENDER, notices.getLast().view().admission(player.id()));
        assertTrue(saved.siege().enemyDied(last, both));
        assertEquals(Siege.Outcome.VICTORY, saved.siege().finishBattle(both));
        assertEquals(notices.getLast(), updates.getLast());
        assertEquals(0, updates.getLast().view().remaining());
    }

    @Test
    void aRecountOfAnOldBattleKeepsItsUnidentifiedEnemies() {
        var data = battle(1);
        var tag = data.save(new CompoundTag(), null);
        tag.putInt("format", 2);
        tag.remove("enemies");
        var saved = SiegeData.load(tag, ZOMBIES);
        var loadedMobs = new BattleEntities<String>(ignored -> fail());
        assertTrue(saved.awaitingEnemies());
        assertTrue(loadedMobs.joinSavedEnemy("old", saved.siege().battleId(), arrivals.getFirst(), saved));
    }

    @Test
    void theFirstActiveTickAfterManualResumeFillsExactlyOnePlace() {
        var data = battle(48);
        assertEquals(100, arrivals.size());
        assertTrue(data.siege().enemyDied(arrivals.getFirst(), solo));
        assertEquals(101, notices.getLast().view().remaining());
        assertTrue(data.onLogout(player, List.of(), () -> {}));
        var paused = reload(data);
        paused.onJoin(player);
        assertTrue(notices.getLast().paused());
        assertEquals(101, notices.getLast().view().remaining());
        assertFalse(paused.siege().deploy(group -> fail()));
        assertEquals(99, paused.siege().view().orElseThrow().enemies().size());
        var siege = paused.siege();
        loaded.set(false);
        assertTrue(siege.resume(player.id(), siege.battleId(), solo));
        assertFalse(siege.resume(player.id(), siege.battleId(), solo));
        assertFalse(siege.deploy(group -> fail()));
        assertEquals(101, notices.getLast().view().remaining());
        loaded.set(true);
        assertTrue(siege.deploy(this::enter));
        assertEquals(101, arrivals.size());
        assertFalse(siege.deploy(group -> fail()));
        assertEquals(100, siege.view().orElseThrow().enemies().size());
        assertEquals(101, siege.view().orElseThrow().remaining());

        var after = reload(paused).siege();
        assertFalse(after.deploy(group -> fail()));
        assertTrue(after.enemyDied(arrivals.get(1), solo));
        assertTrue(after.deploy(this::enter));
        assertEquals(102, arrivals.size());
        assertEquals(100, notices.getLast().view().remaining());
        assertEquals(100, after.view().orElseThrow().enemies().size());
    }
}
