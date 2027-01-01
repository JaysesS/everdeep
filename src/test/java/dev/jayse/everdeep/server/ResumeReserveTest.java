package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.entity.Entity.RemovalReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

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
    private final List<UUID> present = new ArrayList<>();
    private final List<WaveRecovery.Live> living = new ArrayList<>();

    private boolean recover(SiegeData data, BiPredicate<UUID, CompoundTag> spawn) {
        return recover(data, "minecraft:overworld", spawn);
    }

    private boolean recover(SiegeData data, String expectedWorld, BiPredicate<UUID, CompoundTag> spawn) {
        return data.missing.recover(data.siege(), new MissingEnemies.World() {
            public boolean present(UUID id) {
                return present.contains(id);
            }

            public boolean ready(String dimension, int chunkX, int chunkZ) {
                assertEquals(expectedWorld, dimension);
                assertEquals(-1, chunkX);
                assertEquals(0, chunkZ);
                return loaded.get();
            }

            public boolean restore(UUID id, CompoundTag state) {
                return spawn.test(id, state);
            }
        });
    }

    private void assertWounded(CompoundTag expected, CompoundTag actual) {
        var copy = actual.copy();
        var saved = copy.getCompound("NeoForgeData");
        assertTrue(saved.hasUUID(MissingEnemies.REVISION));
        saved.remove(MissingEnemies.REVISION);
        assertEquals(expected, copy);
    }

    private SiegeData battle(int number) {
        var wave = Wave.announce(number, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(siege.advance(wave.preparationTicks(), solo));
        assertTrue(siege.deploy(this::enter));
        return new SiegeData(siege, ignored -> living);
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

    private SiegeData reloadAfterLogout(SiegeData data) {
        var checkpoint = new CompoundTag();
        assertTrue(data.onLogout(player, List.of(), () -> data.save(checkpoint, null)));
        return SiegeData.load(checkpoint, ZOMBIES);
    }

    private WaveRecovery.Live register(long battle, CompoundTag state) {
        var mob = new WaveRecovery.Live(battle, state.getUUID("UUID"), true, state.getCompound("NeoForgeData"), state::copy);
        living.add(mob);
        return mob;
    }

    private CompoundTag wounded(UUID enemy) {
        var state = new CompoundTag();
        state.putString("id", "minecraft:zombie");
        state.putString("Dimension", "minecraft:overworld");
        var pos = new ListTag();
        pos.add(DoubleTag.valueOf(-4.5));
        pos.add(DoubleTag.valueOf(70.0));
        pos.add(DoubleTag.valueOf(0.5));
        state.put("Pos", pos);
        var tags = new ListTag();
        tags.add(StringTag.valueOf("everdeep_wave"));
        state.put("Tags", tags);
        var persistent = new CompoundTag();
        persistent.putLong("everdeep_battle", Siege.FIRST_BATTLE);
        persistent.putInt("everdeep_wave", 1);
        state.put("NeoForgeData", persistent);
        state.putUUID("UUID", enemy);
        state.putFloat("Health", 3.5F);
        var equipment = new CompoundTag();
        equipment.putString("id", "minecraft:iron_helmet");
        equipment.putInt("count", 1);
        var armor = new ListTag();
        for (int i = 0; i < 3; i++) armor.add(new CompoundTag());
        armor.add(equipment);
        state.put("ArmorItems", armor);
        return state;
    }

    @Test
    void aCheckpointAfterRestoringTheLastEnemySurvivesACrashBeforeTheChunkSave() {
        var data = battle(1);
        var last = arrivals.getLast();
        var siege = data.siege();
        for (var enemy : arrivals) if (!last.equals(enemy)) assertTrue(siege.enemyDied(enemy, solo));
        assertTrue(data.missing.removed(siege, siege.battleId(), last, RemovalReason.DISCARDED, () -> wounded(last)));
        assertTrue(recover(data, (id, tag) -> true));
        var saved = reloadAfterLogout(data);
        saved.onJoin(player);
        assertTrue(saved.siege().resume(player.id(), siege.battleId(), solo));
        var emerged = new ArrayList<UUID>();
        for (int tick = 0; tick < 100; tick++) {
            recover(saved, (id, tag) -> {
                assertEquals(3.5F, tag.getFloat("Health"));
                return emerged.add(id);
            });
            assertFalse(saved.siege().deploy(group -> fail()));
            assertEquals(Siege.Outcome.UNDECIDED, saved.siege().finishBattle(solo));
        }
        assertEquals(List.of(last), emerged);
        assertTrue(saved.siege().enemyDied(last, solo));
        assertEquals(Siege.Outcome.VICTORY, saved.siege().finishBattle(solo));
    }

    @Test
    void aLateCopyCannotJoinAfterTheWoundedEnemyHasAlreadyReturned() {
        var data = battle(1);
        var enemy = arrivals.getFirst();
        var battle = data.siege().battleId();
        var world = new BattleEntities<String>(ignored -> {});
        assertTrue(data.missing.removed(data.siege(), battle, enemy, RemovalReason.DISCARDED, () -> wounded(enemy)));
        assertTrue(recover(data, (id, tag) -> {
            register(battle, tag);
            return world.join("wounded", battle, data.siege());
        }));
        assertFalse(world.joinSavedEnemy("unhurt", battle, enemy, "minecraft:overworld", new CompoundTag(), data));
        assertFalse(world.leaving("unhurt", data, battle, enemy, RemovalReason.DISCARDED, () -> wounded(enemy)));
        assertFalse(world.joinSavedEnemy("old dimension", battle, enemy, "minecraft:the_nether", living.getFirst().persistent(), data));
        assertFalse(recover(data, (id, tag) -> fail()));
        assertEquals(List.of("wounded"), world.loaded());
    }

    @Test
    void aReinforcementIsRecoveredOnlyAfterItsSectionHasActuallyLoaded() {
        var data = battle(48);
        var siege = data.siege();
        assertTrue(siege.enemyDied(arrivals.getFirst(), solo));
        assertTrue(siege.deploy(this::enter));
        var incoming = arrivals.getLast();
        var state = wounded(incoming);
        state.getCompound("NeoForgeData").putInt("everdeep_wave", 48);
        var expected = state.copy();
        register(siege.battleId(), state);
        var saved = reloadAfterLogout(data);
        saved.onJoin(player);
        assertFalse(recover(saved, (id, tag) -> fail()));
        loaded.set(false);
        assertTrue(saved.siege().resume(player.id(), siege.battleId(), solo));
        assertFalse(recover(saved, (id, tag) -> fail()));
        assertEquals(101, notices.getLast().view().remaining());
        loaded.set(true);
        assertTrue(recover(saved, (id, tag) -> {
            assertEquals(incoming, id);
            assertWounded(expected, tag);
            return true;
        }));
        assertFalse(recover(saved, (id, tag) -> fail()));
        assertFalse(saved.siege().deploy(group -> fail()));
        assertEquals(100, saved.siege().view().orElseThrow().enemies().size());
        assertEquals(101, saved.siege().view().orElseThrow().remaining());
    }

    @Test
    void aHiddenSectionStillContributesItsRegisteredMobsAtTheFirstSave() {
        var data = battle(1);
        var enemy = arrivals.getLast();
        var state = wounded(enemy);
        register(data.siege().battleId(), state);
        var saved = reload(data);
        assertTrue(recover(saved, (id, tag) -> {
            assertEquals(enemy, id);
            assertEquals(3.5F, tag.getFloat("Health"));
            return true;
        }));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1})
    void anEarlierChunkCannotHealTheLastEnemyAtTheSameCoordinates(long revision) {
        var data = battle(1);
        long battle = data.siege().battleId();
        var enemy = arrivals.getLast();
        var state = wounded(enemy);
        var persistent = state.getCompound("NeoForgeData");
        persistent.putLong(MissingEnemies.REVISION, revision);
        var previous = persistent.copy();
        register(battle, state);
        var saved = reloadAfterLogout(data);
        var world = new BattleEntities<String>(ignored -> {});
        assertFalse(world.joinSavedEnemy("20 HP", battle, enemy, "minecraft:overworld", previous, saved));
        assertTrue(saved.siege().resume(player.id(), battle, solo));
        assertTrue(recover(saved, (id, tag) -> {
            assertEquals(3.5F, tag.getFloat("Health"));
            return world.join("3.5 HP", battle, saved.siege());
        }));
        assertEquals(List.of("3.5 HP"), world.loaded());
    }

    @Test
    void theMatchingChunkOfTheSecondCheckpointLoadsWithoutAReplacement() {
        var data = battle(1);
        var enemy = arrivals.getLast();
        long battle = data.siege().battleId();
        var state = wounded(enemy);
        var persistent = state.getCompound("NeoForgeData");
        register(battle, state);
        living.add(new WaveRecovery.Live(battle, arrivals.getFirst(), false, new CompoundTag(), () -> fail()));
        living.add(new WaveRecovery.Live(battle - 1, arrivals.get(1), true, new CompoundTag(), () -> fail()));
        var firstSave = reload(data);
        var first = persistent.copy();
        state.putFloat("Health", 1.5F);
        var next = reload(data);
        var second = persistent.copy();
        var world = new BattleEntities<String>(ignored -> {});
        assertTrue(world.joinSavedEnemy("first", battle, enemy, "minecraft:overworld", first, firstSave));
        assertFalse(world.joinSavedEnemy("old", battle, enemy, "minecraft:overworld", first, next));
        assertTrue(world.joinSavedEnemy("second", battle, enemy, "minecraft:overworld", second, next));
        present.add(enemy);
        assertFalse(recover(next, (id, tag) -> fail()));
        assertEquals(8, next.siege().view().orElseThrow().remaining());
    }

    @Test
    void aCurrentEntityOnDiskWinsWithoutAnotherSpawnOrPayment() {
        var data = battle(1);
        var enemy = arrivals.getFirst();
        long battle = data.siege().battleId();
        assertTrue(data.missing.removed(data.siege(), battle, enemy, RemovalReason.DISCARDED, () -> wounded(enemy)));
        assertTrue(recover(data, (id, tag) -> {
            register(battle, tag);
            return true;
        }));
        var saved = reload(data);
        var world = new BattleEntities<String>(ignored -> fail());
        var current = living.getFirst().persistent().copy();
        assertTrue(world.joinSavedEnemy("wounded", battle, enemy, "minecraft:overworld", current, saved));
        present.add(enemy);
        assertFalse(recover(saved, (id, tag) -> fail()));
        assertEquals(8, saved.siege().view().orElseThrow().remaining());
        assertEquals(0, saved.siege().view().orElseThrow().assets().coins());
    }

    @Test
    void unloadingBeforeLogoutCannotReplaceTheWoundedEnemyWithAnEarlierChunk() {
        var data = battle(1);
        var siege = data.siege();
        long battle = siege.battleId();
        var last = arrivals.getLast();
        for (var enemy : arrivals) if (!last.equals(enemy)) assertTrue(siege.enemyDied(enemy, solo));
        var world = new BattleEntities<String>(ignored -> {});
        assertTrue(world.join("first", battle, siege));
        var state = wounded(last);
        var persistent = state.getCompound("NeoForgeData");
        state.putFloat("Health", 20.0F);
        var mob = register(battle, state);
        var firstSave = reload(data);
        WaveRecovery.beforeChunkSave(data, mob);
        var oldRevision = persistent.copy();
        assertTrue(world.joinSavedEnemy("20 HP", battle, last, "minecraft:overworld", oldRevision, firstSave));

        state.putFloat("Health", 3.5F);
        WaveRecovery.beforeChunkSave(data, mob);
        var newRevision = persistent.copy();
        assertFalse(world.leaving("first", data, battle, last, RemovalReason.UNLOADED_TO_CHUNK, state::copy));
        living.clear();
        assertFalse(world.joinSavedEnemy("3.5 HP", battle, last, "minecraft:overworld", newRevision, firstSave));
        assertTrue(recover(firstSave, (id, tag) -> {
            assertEquals(last, id);
            assertEquals(20F, tag.getFloat("Health"));
            return true;
        }));
        var saved = reloadAfterLogout(data);
        var reloaded = new BattleEntities<String>(ignored -> {});
        assertFalse(reloaded.joinSavedEnemy("20 HP", battle, last, "minecraft:overworld", oldRevision, saved));
        saved.onJoin(player);
        assertTrue(saved.siege().resume(player.id(), battle, solo));
        assertTrue(recover(saved, (id, tag) -> {
            assertEquals(last, id);
            assertWounded(wounded(last), tag);
            return reloaded.join("3.5 HP", battle, saved.siege());
        }));
        assertEquals(List.of("3.5 HP"), reloaded.loaded());
        assertFalse(recover(saved, (id, tag) -> fail()));
        assertEquals(Siege.Outcome.UNDECIDED, saved.siege().finishBattle(solo));
    }

    @Test
    void anOldNumericMarkerRecoversFromTheSiegeBeforeAcceptingAChunkAgain() {
        var data = battle(1);
        long battle = data.siege().battleId();
        var enemy = arrivals.getFirst();
        register(battle, wounded(enemy));
        var saved = data.save(new CompoundTag(), null);
        var old = saved.getList("liveEnemies", ListTag.TAG_COMPOUND).getCompound(0).getCompound("NeoForgeData");
        old.putLong(MissingEnemies.REVISION, 2);
        var loaded = SiegeData.load(saved, ZOMBIES);
        var world = new BattleEntities<String>(ignored -> {});
        assertFalse(world.joinSavedEnemy("unverified", battle, enemy, "minecraft:overworld", old, loaded));
        living.clear();
        assertTrue(recover(loaded, (id, tag) -> {
            assertEquals(enemy, id);
            assertWounded(wounded(enemy), tag);
            register(battle, tag);
            return true;
        }));
        var current = living.getFirst().persistent().copy();
        var after = reload(loaded);
        assertTrue(world.joinSavedEnemy("verified", battle, enemy, "minecraft:overworld", current, after));
        present.add(enemy);
        assertFalse(recover(after, (id, tag) -> fail()));
    }

    @Test
    void aSecondCrashCannotTurnTheRolledBackWoundIntoTheCurrentSnapshot() {
        var data = battle(1);
        long battle = data.siege().battleId();
        var enemy = arrivals.getLast();
        var state = wounded(enemy);
        state.putFloat("Health", 20F);
        var mob = register(battle, state);
        var firstSave = reload(data);
        state.putFloat("Health", 3.5F);
        WaveRecovery.beforeChunkSave(data, mob);
        var stale = mob.persistent().copy();
        living.clear();

        var world = new BattleEntities<String>(ignored -> {});
        assertFalse(world.joinSavedEnemy("wounded", battle, enemy, "minecraft:overworld", stale, firstSave));
        assertTrue(recover(firstSave, (id, tag) -> {
            assertEquals(20F, tag.getFloat("Health"));
            register(battle, tag);
            return true;
        }));
        WaveRecovery.checkpoint(firstSave, living);
        var secondSave = reloadAfterLogout(firstSave);
        assertFalse(world.joinSavedEnemy("wounded", battle, enemy, "minecraft:overworld", stale, secondSave));
        assertTrue(secondSave.siege().resume(player.id(), battle, solo));
        assertTrue(recover(secondSave, (id, tag) -> {
            assertEquals(enemy, id);
            assertEquals(20F, tag.getFloat("Health"));
            return true;
        }));
    }

    @Test
    void anAbandonedChunkLoadedFirstCannotOverrideTheNextSaveAfterRollback() {
        var data = battle(1);
        long battle = data.siege().battleId();
        var enemy = arrivals.getLast();
        var state = wounded(enemy);
        state.putFloat("Health", 20F);
        var mob = register(battle, state);
        var firstSave = reload(data);
        WaveRecovery.beforeChunkSave(data, mob);
        var original = state.copy();
        state.putFloat("Health", 15F);
        state.getList("Pos", DoubleTag.TAG_DOUBLE).set(0, DoubleTag.valueOf(121.5));
        WaveRecovery.beforeChunkSave(data, mob);
        var stale = mob.persistent().copy();
        living.clear();

        var world = new BattleEntities<String>(ignored -> {});
        var first = original.getCompound("NeoForgeData").copy();
        assertTrue(world.joinSavedEnemy("original", battle, enemy, "minecraft:overworld", first, firstSave));
        present.add(enemy);
        assertFalse(recover(firstSave, (id, tag) -> fail()));
        original.putFloat("Health", 3.5F);
        var current = register(battle, original);
        WaveRecovery.beforeChunkSave(firstSave, current);
        living.clear();
        present.clear();
        var secondSave = reload(firstSave);
        var reloaded = new BattleEntities<String>(ignored -> {});
        assertFalse(reloaded.joinSavedEnemy("15 HP", battle, enemy, "minecraft:overworld", stale, secondSave));
        assertTrue(recover(secondSave, (id, tag) -> {
            assertEquals(enemy, id);
            assertWounded(wounded(enemy), tag);
            return reloaded.join("3.5 HP", battle, secondSave.siege());
        }));
        assertEquals(List.of("3.5 HP"), reloaded.loaded());
    }

    @Test
    void unloadingPreservesTheCurrentCopyAndAllowsItBackIntoTheSameDimension() {
        var data = battle(1);
        var enemy = arrivals.getFirst();
        long battle = data.siege().battleId();
        var world = new BattleEntities<String>(ignored -> fail());
        assertTrue(world.join("first", battle, data.siege()));
        var mob = register(battle, wounded(enemy));
        WaveRecovery.beforeChunkSave(data, mob);
        assertTrue(data.isDirty());
        var revision = mob.persistent().copy();
        assertFalse(world.leaving("first", data, battle, enemy, RemovalReason.UNLOADED_TO_CHUNK, () -> fail()));
        living.clear();
        assertFalse(recover(data, (id, tag) -> fail()));
        var saved = reload(data);
        loaded.set(false);
        assertFalse(recover(saved, (id, tag) -> fail()));
        loaded.set(true);
        assertTrue(world.joinSavedEnemy("loaded", battle, enemy, "minecraft:overworld", revision, saved));
        present.add(enemy);
        assertFalse(recover(saved, (id, tag) -> fail()));
        assertEquals(8, saved.siege().view().orElseThrow().remaining());
    }

    @ParameterizedTest
    @EnumSource(value = RemovalReason.class, names = {"UNLOADED_TO_CHUNK", "UNLOADED_WITH_PLAYER", "CHANGED_DIMENSION"})
    void unloadingAndTravelDoNotRequestACopyOrSubtractAnEnemy(RemovalReason reason) {
        var data = battle(1);
        var enemy = arrivals.getFirst();
        assertFalse(data.missing.removed(data.siege(), data.siege().battleId(), enemy, reason, () -> fail()));
        var restored = reload(data);
        assertFalse(recover(restored, (id, tag) -> fail()));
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
        assertTrue(siege.enemyDied(arrivals.getFirst(), solo));
        long payment = siege.view().orElseThrow().assets().coins();
        assertTrue(payment > 0);
        for (var enemy : arrivals.subList(1, arrivals.size() - 1)) assertTrue(siege.enemyDied(enemy, solo));
        var before = siege.view().orElseThrow();
        var state = wounded(last);
        assertTrue(data.missing.removed(siege, siege.battleId(), last, RemovalReason.DISCARDED, () -> state));
        assertFalse(data.missing.removed(siege, siege.battleId(), last, RemovalReason.DISCARDED, () -> fail()));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(solo));
        assertTrue(siege.pauseIfNeeded(List.of()));
        var paused = reload(data);
        paused.onJoin(player);
        assertEquals(1, notices.getLast().view().remaining());
        assertFalse(recover(paused, (id, tag) -> fail()));
        assertTrue(paused.siege().resume(player.id(), siege.battleId(), solo));
        assertFalse(recover(paused, (id, tag) -> {
            tag.putFloat("Health", 20);
            return false;
        }));
        var retry = reload(paused);
        var restored = retry.siege();
        assertEquals(before, restored.view().orElseThrow());
        assertTrue(recover(retry, (id, tag) -> {
            assertEquals(last, id);
            assertWounded(wounded(last), tag);
            return true;
        }));
        assertEquals(before, restored.view().orElseThrow());
        assertEquals(payment * (arrivals.size() - 1), before.assets().coins());
        assertFalse(restored.deploy(group -> fail()));
        var after = reload(retry);
        present.add(last);
        assertFalse(recover(after, (id, tag) -> fail()));
        assertTrue(after.siege().enemyDied(last, solo));
        assertFalse(after.siege().enemyDied(last, solo));
        assertEquals(Siege.Outcome.VICTORY, after.siege().finishBattle(solo));
        assertEquals(payment * arrivals.size(), notices.getLast().view().assets().coins());
        assertEquals(Siege.Stage.REWARD, notices.getLast().view().stage());
    }

    @Test
    void aReentrantRecoveryCannotCreateTwoCopiesOfTheSameEnemy() {
        var data = battle(1);
        var siege = data.siege();
        var enemy = arrivals.getFirst();
        assertTrue(data.missing.removed(siege, siege.battleId(), enemy, RemovalReason.DISCARDED, () -> wounded(enemy)));
        assertTrue(recover(data, (id, tag) -> {
            assertFalse(recover(data, (other, copy) -> fail()));
            return true;
        }));
        assertFalse(recover(data, (id, tag) -> fail()));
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
        state.getCompound("NeoForgeData").putInt("everdeep_wave", 60);
        state.putString("id", "everdeep:breach_golem");
        assertTrue(data.missing.removed(siege, siege.battleId(), boss, RemovalReason.DISCARDED, () -> state));
        var saved = data.save(new CompoundTag(), null);
        assertEquals(SiegeData.FORMAT, saved.getInt("format"));
        var restored = SiegeData.load(saved, ZOMBIES);
        var after = restored.siege();
        assertFalse(after.deploy(group -> fail()));
        assertTrue(recover(restored, (id, tag) -> {
            assertWounded(state, tag);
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
        assertFalse(recover(data, (enemy, tag) -> fail()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(solo));
        var saved = reload(data);
        assertFalse(recover(saved, (enemy, tag) -> fail()));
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
        assertFalse(loadedMobs.joinSavedEnemy("dead", battle, id, "minecraft:overworld", new CompoundTag(), saved));
        assertTrue(loadedMobs.joinSavedEnemy("alive", battle, arrivals.getLast(), "minecraft:overworld", new CompoundTag(), saved));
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
        assertFalse(loadedMobs.joinSavedEnemy("unhurt", battle, enemy, "minecraft:overworld", new CompoundTag(), saved));
        assertEquals(List.of("unhurt"), discarded);
        assertTrue(recover(saved, (id, tag) -> {
            assertWounded(wounded(enemy), tag);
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
        assertTrue(recover(saved, (id, tag) -> id.equals(last)));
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

    private SiegeData recount() {
        var data = battle(1);
        var tag = data.save(new CompoundTag(), null);
        tag.putInt("format", 2);
        tag.remove("enemies");
        var saved = SiegeData.load(tag, ZOMBIES);
        assertTrue(saved.awaitingEnemies());
        saved.onJoin(player);
        return saved;
    }

    @Test
    void aRecountOfAnOldBattleKeepsItsUnidentifiedEnemies() {
        var saved = recount();
        var loadedMobs = new BattleEntities<String>(ignored -> fail());
        assertTrue(loadedMobs.joinSavedEnemy("old", saved.siege().battleId(), arrivals.getFirst(), "minecraft:overworld", new CompoundTag(), saved));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anEnemySavedDuringRecountKeepsItsPlaceUntilRecoveryAndActualDeath(boolean discarded) {
        var data = recount();
        var mobs = new BattleEntities<String>(ignored -> fail());
        var first = arrivals.getFirst();
        var survivor = arrivals.getLast();
        long id = data.siege().battleId();
        var dimension = discarded ? "minecraft:overworld" : "minecraft:the_end";
        var state = wounded(survivor);
        state.putString("Dimension", dimension);
        var persistent = state.getCompound("NeoForgeData").copy();
        assertTrue(mobs.joinSavedEnemy("first", id, first, "minecraft:overworld", persistent, data));
        assertTrue(mobs.joinSavedEnemy("second", id, survivor, dimension, persistent, data));
        if (discarded) {
            assertTrue(mobs.leaving("second", data, id, survivor, RemovalReason.DISCARDED, state::copy));
        } else {
            WaveRecovery.beforeChunkSave(data, new WaveRecovery.Live(id, survivor, true, persistent, state::copy));
        }
        assertTrue(data.enemyDied(id, first, Wave.Rank.REGULAR, solo));
        var payment = data.siege().view().orElseThrow().assets().coins();
        assertTrue(payment > 0);
        var saved = reload(data);
        saved.restoreEnemies(Map.of(), solo);
        assertEquals(Siege.Outcome.UNDECIDED, saved.siege().finishBattle(solo));
        assertEquals(1, notices.getLast().view().remaining());
        assertEquals(payment, notices.getLast().view().assets().coins());
        var after = reload(saved);
        loaded.set(false);
        assertFalse(recover(after, dimension, (enemy, tag) -> fail()));
        loaded.set(true);
        assertTrue(recover(after, dimension, (enemy, tag) -> {
            assertEquals(survivor, enemy);
            assertWounded(state, tag);
            return true;
        }));
        assertFalse(after.enemyDied(id, first, Wave.Rank.REGULAR, solo));
        assertTrue(after.enemyDied(id, survivor, Wave.Rank.REGULAR, solo));
        assertEquals(Siege.Outcome.VICTORY, after.siege().finishBattle(solo));
        assertEquals(payment * 2, notices.getLast().view().assets().coins());
    }

    @Test
    void theRecountCannotReplaceAWoundedEnemyWithAnOlderCopy() {
        var data = recount();
        var discarded = new ArrayList<String>();
        var mobs = new BattleEntities<String>(discarded::add);
        var enemy = arrivals.getFirst();
        long id = data.siege().battleId();
        var state = wounded(enemy);
        var current = state.getCompound("NeoForgeData").copy();
        assertTrue(mobs.joinSavedEnemy("first", id, enemy, "minecraft:overworld", current, data));
        WaveRecovery.beforeChunkSave(data, new WaveRecovery.Live(id, enemy, true, current, state::copy));
        var saved = reload(data);
        var stale = current.copy();
        stale.putUUID(MissingEnemies.REVISION, new UUID(9, 99));
        assertFalse(mobs.joinSavedEnemy("20 HP", id, enemy, "minecraft:overworld", stale, saved));
        assertFalse(mobs.joinSavedEnemy("wrong world", id, enemy, "minecraft:the_end", current, saved));
        assertEquals(List.of("20 HP", "wrong world"), discarded);
        assertTrue(mobs.joinSavedEnemy("3.5 HP", id, enemy, "minecraft:overworld", current, saved));
        assertTrue(saved.enemyDied(id, enemy, Wave.Rank.REGULAR, solo));
        saved.restoreEnemies(Map.of(), solo);
        assertEquals(Siege.Outcome.VICTORY, saved.siege().finishBattle(solo));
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
