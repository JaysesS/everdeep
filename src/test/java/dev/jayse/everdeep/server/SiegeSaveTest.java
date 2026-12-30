package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class SiegeSaveTest {
    private static final UUID DEFENDER = new UUID(1, 2);
    private static final UUID ENEMY = new UUID(2, 3);

    @Test
    void aFutureSaveWithDifferentReturnRecordsIsPreservedWithoutDecodingThem() {
        var future = new CompoundTag();
        future.putInt("format", 5);
        var returns = new ListTag();
        returns.add(new IntArrayTag(new int[]{1, 2}));
        future.put("returns", returns);
        var data = SiegeData.load(future, null);
        assertFalse(data.readable());
        assertThrows(IllegalStateException.class, data::siege);
        assertEquals(future, data.save(new CompoundTag(), null));
    }

    @Test
    void twoEntrancesAndOneSharedExitSurviveRestartWithoutACore() {
        var data = new SiegeData();
        var exit = new Cell(0, 93, 0);
        var entries = Map.of(DEFENDER, new Cell(-420, 68, -76), new UUID(78, 32), new Cell(520, 72, 400));
        data.siege().restoreExpeditions(new Expeditions(exit, entries));
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), null);
        assertEquals(exit, loaded.siege().expeditions().exit());
        assertEquals(entries, loaded.siege().expeditions().entrances());
        assertTrue(loaded.siege().view().isEmpty());
    }

    private static CompoundTag battle(int format) {
        var tag = new CompoundTag();
        tag.putInt("format", format);
        tag.putLong("center", 0L);
        tag.putDouble("health", 950);
        tag.putInt("participants", 1);
        tag.putString("stage", "BATTLE");
        tag.putInt("wave", 2);
        tag.putInt("deployed", 1);
        var defenders = new ListTag();
        defenders.add(NbtUtils.createUUID(DEFENDER));
        tag.put("defenders", defenders);
        var group = new CompoundTag();
        group.putString("enemy", "ZOMBIE");
        group.putString("direction", "NORTH");
        group.putInt("count", 1);
        var groups = new ListTag();
        groups.add(group);
        tag.put("groups", groups);
        return tag;
    }

    @Test
    void olderBattleMustWaitForLoadedEnemiesBeforeAnyVictory() {
        var saved = SiegeData.load(battle(2), null);
        assertTrue(saved.awaitingEnemies());
        assertEquals(2, saved.save(new CompoundTag(), null).getInt("format"));
        saved.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), List.of());
        assertFalse(saved.awaitingEnemies());
        var reloaded = SiegeData.load(saved.save(new CompoundTag(), null), null);
        assertFalse(reloaded.awaitingEnemies());
        assertEquals(1, reloaded.siege().view().orElseThrow().remaining());
        assertTrue(reloaded.siege().enemyDied(ENEMY, List.of()));
    }

    @Test
    void activeRewardVoteSurvivesNativeSaveRoundTrip() {
        var tag = battle(3);
        tag.putString("stage", "REWARD");
        tag.putInt("ticks", 144);
        var votes = new CompoundTag();
        votes.putString(DEFENDER.toString(), "DAMAGE");
        tag.put("votes", votes);
        var earned = new CompoundTag();
        earned.putInt("HEART", 1);
        tag.put("earned", earned);
        tag.putString("last", "HEART");
        var data = SiegeData.load(tag, null);
        var after = SiegeData.load(data.save(new CompoundTag(), null), null).siege().view().orElseThrow();
        assertEquals(144, after.ticksLeft());
        assertEquals(WaveRewards.Bonus.DAMAGE, after.rewards().votes().get(DEFENDER));
        assertEquals(1, after.rewards().count(WaveRewards.Bonus.HEART));
        assertEquals(data.siege().view().orElseThrow(), after);
    }

    @Test
    void aZombieThroughAPortalStillPreventsVictoryWhenLoadingAnOlderBattle() {
        for (var world : List.of(Siege.Dimension.NETHER, Siege.Dimension.END)) {
            var data = SiegeData.load(battle(2), null);
            data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(), world, Set.of(ENEMY)), List.of());
            var siege = data.siege();
            assertEquals(1, siege.view().orElseThrow().remaining());
            assertTrue(siege.enemyDied(ENEMY, List.of()));
        }
    }

    @Test
    void theFirstPlayerReceivesOnlyTheRecoveredCount() {
        var data = SiegeData.load(battle(2), null);
        var notices = new ArrayList<Participant.Notice>();
        var member = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notices::add);
        data.onJoin(member);
        assertTrue(notices.isEmpty());
        data.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(ENEMY)), List.of(member));
        assertEquals(1, notices.size());
        assertTrue(notices.getFirst().announcement());
        assertEquals(1, notices.getFirst().view().remaining());
    }

    @Test
    void firstModelWaitsTwentyTicksForAnotherHitEvenAfterReloading() {
        var data = SiegeData.load(battle(2), null);
        data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), List.of());
        var hits = List.of(new CoreAttack(ENEMY, 0.5, 3.0, 0.5, part -> true));
        assertFalse(data.siege().strikeCore(40, hits, List.of()).isEmpty());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), null).siege();
        assertTrue(restored.strikeCore(40, hits, List.of()).isEmpty());
        assertTrue(restored.strikeCore(59, hits, List.of()).isEmpty());
        assertEquals(data.siege().view().orElseThrow().health(), restored.view().orElseThrow().health());
        assertFalse(restored.strikeCore(60, hits, List.of()).isEmpty());
        assertEquals(940, restored.view().orElseThrow().health());
    }

    @Test
    void aSavedDeathEndsOnlyOnceAndOldWaveEntitiesStayExpiredAcrossRestarts() {
        var data = SiegeData.load(battle(2), null);
        data.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(ENEMY)), List.of());
        var wave = data.siege().battleId();
        assertTrue(data.siege().defenderDied(DEFENDER));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), null);
        assertEquals(Siege.Outcome.DEFEAT, restored.siege().finishBattle(List.of()));
        var after = SiegeData.load(restored.save(new CompoundTag(), null), null).siege();
        assertTrue(after.view().isEmpty());
        assertTrue(after.expired(wave));
        assertNotEquals(wave, after.battleId());
        assertEquals(Siege.Outcome.UNDECIDED, after.finishBattle(List.of()));
    }

    @Test
    void reloadingAfterLossRetainsHistoryButNoTreasuryShopOrEnemyWorks() {
        var tag = battle(4);
        tag.putInt("defeats", 4);
        tag.putInt("bestClearedWave", 15);
        tag.putLong("coins", 200);
        var shop = new ListTag();
        shop.add(StringTag.valueOf("minecraft:iron_ingot"));
        tag.put("shop", shop);
        var works = new ListTag();
        var bridge = new CompoundTag();
        bridge.putLong("pos", 1234L);
        bridge.putString("block", "minecraft:oak_planks");
        works.add(bridge);
        tag.put("works", works);
        var before = SiegeData.load(tag, null);
        var active = SiegeData.load(before.save(new CompoundTag(), null), null);
        var assets = active.siege().view().orElseThrow().assets();
        assertEquals(200, assets.coins());
        assertTrue(assets.shop().contains("minecraft:iron_ingot"));
        assertEquals(1, assets.builderWorks().size());
        active.siege().defenderDied(DEFENDER);
        assertEquals(Siege.Outcome.DEFEAT, active.siege().finishBattle(List.of()));
        var saved = active.save(new CompoundTag(), null);
        var after = SiegeData.load(saved, null).siege();
        assertTrue(after.view().isEmpty());
        assertEquals(new Siege.History(5, 15), after.history());
        assertTrue(after.pendingReturns().contains(DEFENDER));
        assertFalse(saved.contains("coins"));
        assertFalse(saved.contains("shop"));
        assertFalse(saved.contains("works"));
    }

    @Test
    void repairSavesHealthAndBalanceTogetherButNotPendingOffers() {
        var tag = battle(4);
        tag.putLong("coins", 12);
        var data = SiegeData.load(tag, null);
        var player = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var siege = data.siege();
        var center = siege.view().orElseThrow().center();
        siege.offerRepair(player, center, ENEMY, false).orElseThrow();
        assertEquals(CoreRepair.Result.REPAIRED,
                siege.repair(DEFENDER, ENEMY, CoreRepair.Payment.COINS, p -> fail(), List.of(player)));
        siege.offerRepair(player, center, DEFENDER, false).orElseThrow();
        var restored = SiegeData.load(data.save(new CompoundTag(), null), null).siege();
        assertEquals(1000, restored.view().orElseThrow().health());
        assertEquals(2, restored.view().orElseThrow().assets().coins());
        assertTrue(restored.repairOffer(DEFENDER).isEmpty());
    }

    @Test
    void discoveringOlderEnemiesDoesNotLoseAnAlreadyOpenedRepair() {
        var data = SiegeData.load(battle(2), null);
        var member = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var center = data.siege().view().orElseThrow().center();
        var token = new UUID(3, 4);
        data.siege().offerRepair(member, center, token, false).orElseThrow();
        data.restoreEnemies(Map.of(Siege.Dimension.NETHER, Set.of(ENEMY)), List.of(member));
        var spent = new ArrayList<CoreRepair.Payment>();
        assertEquals(CoreRepair.Result.REPAIRED, data.siege().repair(DEFENDER, token,
                CoreRepair.Payment.IRON, spent::add, List.of(member)));
        assertEquals(List.of(CoreRepair.Payment.IRON), spent);
        assertEquals(1000, data.siege().view().orElseThrow().health());
        assertEquals(Set.of(ENEMY), data.siege().view().orElseThrow().enemies());
    }

    @Test
    void storagePersistsCountsBeyondLongWithoutKeepingSessionTokens() {
        var data = SiegeData.load(battle(4), null);
        var player = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var online = List.of(player);
        var siege = data.siege();
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
        siege.deliver("minecraft:raw_iron", 3, online);
        var tag = data.save(new CompoundTag(), null);
        var stock = tag.getCompound("stock");
        var count = BigInteger.valueOf(Long.MAX_VALUE);
        stock.putByteArray("minecraft:cobblestone", count.toByteArray());
        var restored = SiegeData.load(tag, null);
        var active = restored.siege();
        active.openStorage(player, active.view().orElseThrow().center(), ENEMY);
        active.deliver("minecraft:cobblestone", 5, online);
        var copy = SiegeData.load(restored.save(new CompoundTag(), null), null).siege();
        assertEquals(Map.of("minecraft:raw_iron", BigInteger.valueOf(3),
                "minecraft:cobblestone", count.add(BigInteger.valueOf(5))), copy.view().orElseThrow().assets().stock());
        assertTrue(copy.storageAccess(DEFENDER).isEmpty());
    }

    private SiegeData placed() {
        var data = new SiegeData();
        var target = new Siege.Target(new Cell(15, 63, 42), new Cell(15, 62, 42));
        var player = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var site = new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        };
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(
                target, Siege.Dimension.OVERWORLD, true, target, site, List.of(player)));
        return data;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ordinaryDeathKeepsTheWorldsInventoryResultAcrossRestart(boolean keepInventory) {
        var data = placed();
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(keepInventory, null);
        var playerTag = new CompoundTag();
        playerTag.put("Inventory", MiningRecoveryTest.inventory("iron_pickaxe", 1));
        var ground = new ListTag();
        var dead = new Participant(DEFENDER, Siege.Dimension.MINING, false, false, n -> {});
        var notices = new ArrayList<Participant.Notice>();
        var alive = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notices::add);
        var siege = data.siege();
        assertTrue(siege.deliver("minecraft:raw_iron", 3, List.of(alive)));
        notices.clear();
        var before = siege.view().orElseThrow();
        assertFalse(Siege.canSetSpawn(dead.dimension()));
        assertFalse(siege.defenderDied(dead));
        // The world owns drops and the respawn inventory. Supply both vanilla outcomes.
        if (!rules.getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            ground.addAll(playerTag.getList("Inventory", Tag.TAG_COMPOUND));
            playerTag.put("Inventory", new ListTag());
        }
        playerTag.putString("Dimension", "minecraft:overworld");
        assertFalse(siege.respawn(alive, List.of(alive)));
        assertEquals(before, notices.getLast().view());
        assertTrue(siege.disconnected(alive, List.of()));
        var saved = SiegeData.load(data.save(new CompoundTag(), null), null);
        var persisted = new CompoundTag();
        var restored = MiningWorlds.login(playerTag.copy(), saved, DEFENDER, persisted);
        saved.onJoin(alive);
        assertTrue(notices.getLast().paused());
        assertTrue(saved.siege().resume(DEFENDER, siege.battleId(), List.of(alive)));
        var current = notices.getLast().view();
        WaitingMode.sync(persisted, GameType.SURVIVAL, current.watchOnly(DEFENDER), mode -> fail());
        assertEquals(before, current);
        assertEquals(new Siege.History(0, 0), saved.siege().history());
        assertTrue(saved.siege().pendingReturns().isEmpty());
        assertEquals("minecraft:overworld", restored.getString("Dimension"));
        var pick = MiningRecoveryTest.inventory("iron_pickaxe", 1);
        assertEquals(keepInventory ? pick : new ListTag(), restored.get("Inventory"));
        assertEquals(keepInventory ? new ListTag() : pick, ground);
    }

    @Test
    void serverEnforcedSurvivalReplacesCreativeOnRejoiningTheSameBattle() {
        var saved = new CompoundTag();
        var changes = new ArrayList<GameType>();
        WaitingMode.sync(saved, GameType.CREATIVE, true, changes::add);
        var reloaded = saved.copy();
        WaitingMode.sync(reloaded, GameType.SURVIVAL, true, changes::add);
        WaitingMode.sync(reloaded, GameType.SPECTATOR, false, changes::add);
        assertEquals(List.of(GameType.SPECTATOR, GameType.SPECTATOR, GameType.SURVIVAL), changes);
    }

    @Test
    void waitingThroughReloadDoesNotGrantAdmissionOrReplaceTheOriginalGameMode() {
        var data = placed();
        var player = new Participant(DEFENDER, Siege.Dimension.END, true, false, notice -> {});
        var fallen = new Participant(new UUID(3, 3), Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var notices = new ArrayList<Participant.Notice>();
        var guest = new Participant(new UUID(4, 4), Siege.Dimension.OVERWORLD, true, false, notices::add);
        var siege = data.siege();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(player, fallen)));
        assertTrue(siege.defenderDied(fallen.id()));
        data.onJoin(guest);
        var saved = new CompoundTag();
        var changes = new ArrayList<GameType>();
        WaitingMode.sync(saved, GameType.ADVENTURE, notices.getLast().view().watchOnly(guest.id()), changes::add);
        assertEquals(List.of(GameType.SPECTATOR), changes);
        assertTrue(siege.disconnected(player, List.of(guest, fallen)));
        var reloaded = SiegeData.load(data.save(new CompoundTag(), null), null);
        var restored = reloaded.siege();
        var persisted = saved.copy();
        notices.clear();
        reloaded.onJoin(guest);
        var paused = notices.getFirst();
        assertTrue(paused.paused());
        assertTrue(paused.view().watchOnly(guest.id()));
        assertEquals(Siege.Admission.OBSERVER, paused.view().admission(fallen.id()));
        assertEquals(Siege.Admission.DEFENDER, paused.view().admission(DEFENDER));
        assertFalse(paused.view().watchOnly(DEFENDER));
        WaitingMode.sync(persisted, GameType.SPECTATOR, true, changes::add);
        assertFalse(restored.resume(guest.id(), siege.battleId(), List.of(guest)));
        var team = List.of(guest, player);
        assertTrue(restored.resume(DEFENDER, siege.battleId(), team));
        assertTrue(notices.getLast().view().watchOnly(guest.id()));
        assertTrue(restored.defenderDied(DEFENDER));
        assertEquals(Siege.Outcome.DEFEAT, restored.finishBattle(team));
        assertFalse(notices.getLast().view().watchOnly(guest.id()));
        WaitingMode.sync(persisted, GameType.SPECTATOR, false, changes::add);
        WaitingMode.sync(persisted, GameType.ADVENTURE, false, changes::add);
        assertEquals(List.of(GameType.SPECTATOR, GameType.ADVENTURE), changes);
        assertFalse(restored.pendingReturns().contains(guest.id()));
    }

    @Test
    void pausedSaveNeedsAnExplicitResumeAfterEachRestart() {
        var data = placed();
        var offline = data.siege();
        var notices = new ArrayList<Participant.Notice>();
        var player = new Participant(DEFENDER, Siege.Dimension.NETHER, true, false, notices::add);
        assertTrue(offline.advance(offline.view().orElseThrow().ticksLeft(), List.of(player)));
        var before = offline.view().orElseThrow();
        assertTrue(offline.disconnected(player, List.of()));
        notices.clear();
        var returned = SiegeData.load(data.save(new CompoundTag(), null), null);
        returned.onJoin(player);
        assertTrue(notices.getFirst().paused());
        assertEquals(before, notices.getFirst().view());
        var again = SiegeData.load(returned.save(new CompoundTag(), null), null);
        notices.clear();
        again.onJoin(player);
        assertTrue(notices.getFirst().paused());
        assertTrue(again.siege().resume(DEFENDER, offline.battleId(), List.of(player)));
        assertEquals(before, notices.getLast().view());
        assertFalse(notices.getLast().paused());
        assertFalse(SiegeData.load(again.save(new CompoundTag(), null), null).siege().paused());
    }

    @Test
    void returningFromAnotherWorldRestoresTheExactPreparationTime() {
        var data = placed();
        var notices = new ArrayList<Participant.Notice>();
        var end = new Participant(DEFENDER, Siege.Dimension.END, true, false, notices::add);
        var team = List.of(end);
        assertFalse(data.siege().pauseIfNeeded(team));
        data.siege().advance(data.siege().view().orElseThrow().ticksLeft() - 2384, team);
        assertTrue(data.siege().disconnected(end, List.of()));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), null);
        var siege = restored.siege();
        notices.clear();
        restored.onJoin(end);
        assertTrue(notices.getFirst().paused());
        assertEquals(2384, notices.getFirst().view().ticksLeft());
        assertFalse(siege.advance(40000, team));
        assertTrue(siege.resume(DEFENDER, siege.battleId(), team));
        assertEquals(2384, notices.getLast().view().ticksLeft());
        siege.advance(1, team);
        assertEquals(2383, siege.view().orElseThrow().ticksLeft());
    }
}
