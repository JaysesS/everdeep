package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.CoreAttack;
import dev.jayse.everdeep.siege.CoreRepair;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static org.junit.jupiter.api.Assertions.*;

class SiegeSaveTest {
    private static final UUID DEFENDER = new UUID(1, 2);
    private static final UUID ENEMY = new UUID(2, 3);

    @Test
    void aFutureSaveWithDifferentReturnRecordsIsPreservedWithoutDecodingThem() {
        var future = new CompoundTag();
        future.putInt("format", SiegeData.FORMAT + 1);
        var returns = new ListTag();
        returns.add(new IntArrayTag(new int[]{1, 2}));
        future.put("returns", returns);
        var data = SiegeData.load(future, ZOMBIES);
        assertFalse(data.readable());
        assertThrows(IllegalStateException.class, data::siege);
        assertEquals(future, data.save(new CompoundTag(), null));
    }

    @Test
    void twoEntrancesAndOneSharedExitSurviveRestartWithoutACore() {
        var data = new SiegeData(ZOMBIES);
        var exit = new Cell(0, 93, 0);
        var entries = Map.of(DEFENDER, new Cell(-420, 68, -76), new UUID(78, 32), new Cell(520, 72, 400));
        data.siege().restoreExpeditions(new Expeditions(exit, entries));
        var loaded = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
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
    void aDefenderJoiningBeforeTheEnemyRecountIsAlreadyPresentForTheNextFall() {
        var old = battle(2);
        old.getList("defenders", Tag.TAG_INT_ARRAY).add(NbtUtils.createUUID(ally.id()));
        var data = SiegeData.load(old, ZOMBIES);
        var siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        data.onJoin(defender);
        assertTrue(siege.resume(DEFENDER, siege.battleId(), List.of(defender)));
        var first = new RecountMessages(data, DEFENDER);
        var second = new RecountMessages(data, ally.id());
        var onlineAlly = second.member(false);
        data.onJoin(onlineAlly);
        assertTrue(second.full.isEmpty());
        assertTrue(data.awaitingEnemies());
        assertTrue(siege.defenderDied(first.member(false)));
        first.assertStatus("observer");
        second.assertStatus("defender");
        var observer = first.member(true);
        var present = List.of(observer, onlineAlly);
        assertFalse(siege.pauseAfterCombat(present, () -> fail("the ally is already online")));
        assertFalse(siege.paused());
        data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), present);
        for (var player : List.of(first, second)) {
            assertEquals(1, player.full.size());
            var notice = player.full.getFirst();
            assertFalse(notice.paused());
            assertEquals(1, notice.view().remaining());
            assertTrue(notice.view().livingDefender(ally.id()));
            assertEquals(Siege.Admission.OBSERVER, notice.view().admission(DEFENDER));
        }
        assertTrue(siege.enemyDied(ENEMY, present));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(present));
    }

    private static final class RecountMessages {
        final List<Component> chat = new ArrayList<>();
        final List<Component> bar = new ArrayList<>();
        final List<Participant.Notice> full = new ArrayList<>();
        final SiegeData data;
        final UUID id;

        RecountMessages(SiegeData data, UUID id) {
            this.data = data;
            this.id = id;
        }

        Participant member(boolean spectator) {
            return new Participant(id, Siege.Dimension.OVERWORLD, true, spectator, notice -> {
                if (!SiegeDisplay.recount(data, notice, id, chat::add, bar::add)) full.add(notice);
            });
        }

        void assertStatus(String status) {
            var expected = Component.translatable("everdeep.siege.personal", Component.translatable("everdeep.admission." + status),
                    Component.translatable("everdeep.pause.recovering", 2));
            assertEquals(List.of(expected), chat);
            assertEquals(chat, bar);
            assertTrue(full.isEmpty());
        }
    }

    @Test
    void aRealDeathBeforeTheOldWorldRecountPaysOnceEvenIfTheChunkAndWorldReload() {
        var saved = SiegeData.load(battle(2), ZOMBIES);
        var messages = new RecountMessages(saved, DEFENDER);
        var member = messages.member(false);
        saved.onJoin(member);
        var rejected = new ArrayList<String>();
        var mobs = new BattleEntities<String>(rejected::add);
        var old = new CompoundTag();
        old.putInt("everdeep_wave", 2);
        long id = saved.siege().battleId();
        assertTrue(mobs.joinSavedEnemy("zombie", id, ENEMY, "minecraft:overworld", old, saved));
        assertTrue(saved.enemyDied(id, ENEMY, Wave.Rank.REGULAR, List.of(member)));
        assertTrue(saved.awaitingEnemies());
        assertTrue(messages.full.isEmpty());
        long payment = saved.siege().view().orElseThrow().assets().coins();
        assertTrue(payment > 0);
        assertFalse(saved.enemyDied(id, ENEMY, Wave.Rank.REGULAR, List.of(member)));
        var restored = SiegeData.load(saved.save(new CompoundTag(), null), ZOMBIES);
        assertTrue(restored.awaitingEnemies());
        assertFalse(mobs.joinSavedEnemy("old copy", id, ENEMY, "minecraft:overworld", old, restored));
        assertEquals(List.of("old copy"), rejected);
        assertFalse(restored.enemyDied(id, ENEMY, Wave.Rank.REGULAR, List.of(defender)));
        var notices = new ArrayList<Participant.Notice>();
        var online = List.of(new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notices::add));
        restored.restoreEnemies(Map.of(), online);
        assertFalse(restored.awaitingEnemies());
        assertEquals(Siege.Outcome.VICTORY, restored.siege().finishBattle(online));
        assertEquals(payment, notices.getLast().view().assets().coins());
        assertEquals(payment, notices.getLast().view().assets().earned());
    }

    @Test
    void recountPaysOnlyThisWaveAndKeepsTheSurvivingEnemyAfterRestart() {
        var old = battle(2);
        old.putInt("deployed", 2);
        old.getList("groups", Tag.TAG_COMPOUND).getCompound(0).putInt("count", 2);
        var data = SiegeData.load(old, ZOMBIES);
        var online = List.of(defender);
        data.onJoin(defender);
        long id = data.siege().battleId();
        var other = new UUID(3, 5);
        var tags = new CompoundTag();
        var discarded = new ArrayList<String>();
        var mobs = new BattleEntities<String>(discarded::add);
        tags.putInt("everdeep_wave", 1);
        assertFalse(mobs.joinSavedEnemy("previous", id, ENEMY, "minecraft:overworld", tags, data));
        assertFalse(data.enemyDied(id, ENEMY, Wave.Rank.REGULAR, online));
        tags.putInt("everdeep_wave", 2);
        assertFalse(mobs.joinSavedEnemy("wrong battle", id + 1, ENEMY, "minecraft:overworld", tags, data));
        assertEquals(List.of("previous", "wrong battle"), discarded);
        assertTrue(mobs.joinSavedEnemy("first", id, ENEMY, "minecraft:overworld", tags, data));
        assertTrue(mobs.joinSavedEnemy("second", id, other, "minecraft:the_end", tags, data));
        assertTrue(data.enemyDied(id, ENEMY, Wave.Rank.REGULAR, online));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        restored.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(other)), online);
        assertEquals(Siege.Outcome.UNDECIDED, restored.siege().finishBattle(online));
        var view = restored.siege().view().orElseThrow();
        assertEquals(Set.of(other), view.enemies());
        assertTrue(view.assets().coins() > 0);
        assertFalse(restored.enemyDied(id, ENEMY, Wave.Rank.REGULAR, online));
        assertTrue(restored.enemyDied(id, other, Wave.Rank.REGULAR, online));
        assertEquals(Siege.Outcome.VICTORY, restored.siege().finishBattle(online));
        assertEquals(view.assets().coins() * 2, restored.siege().view().orElseThrow().assets().coins());
    }

    @Test
    void olderBattleMustWaitForLoadedEnemiesBeforeAnyVictory() {
        var saved = SiegeData.load(battle(2), ZOMBIES);
        assertTrue(saved.awaitingEnemies());
        assertEquals(2, saved.save(new CompoundTag(), null).getInt("format"));
        saved.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), List.of());
        assertFalse(saved.awaitingEnemies());
        var reloaded = SiegeData.load(saved.save(new CompoundTag(), null), ZOMBIES);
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
        var data = SiegeData.load(tag, ZOMBIES);
        var after = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege().view().orElseThrow();
        assertEquals(144, after.ticksLeft());
        assertEquals(new WaveRewards.Vote(WaveRewards.Bonus.DAMAGE, 1), after.rewards().votes().get(DEFENDER));
        assertEquals(1, after.rewards().count(WaveRewards.Bonus.HEART));
        assertEquals(data.siege().view().orElseThrow(), after);
    }

    @Test
    void aZombieThroughAPortalStillPreventsVictoryWhenLoadingAnOlderBattle() {
        for (var world : List.of(Siege.Dimension.NETHER, Siege.Dimension.END)) {
            var data = SiegeData.load(battle(2), ZOMBIES);
            data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(), world, Set.of(ENEMY)), List.of());
            var siege = data.siege();
            assertEquals(1, siege.view().orElseThrow().remaining());
            assertTrue(siege.enemyDied(ENEMY, List.of()));
        }
    }

    @Test
    void theFirstPlayerReceivesOnlyTheRecoveredCount() {
        var data = SiegeData.load(battle(2), ZOMBIES);
        var messages = new RecountMessages(data, DEFENDER);
        var member = messages.member(false);
        var notices = messages.full;
        data.onJoin(member);
        messages.assertStatus("defender");
        assertTrue(notices.isEmpty());
        data.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(ENEMY)), List.of(member));
        assertEquals(1, notices.size());
        assertTrue(notices.getFirst().announcement());
        assertEquals(1, notices.getFirst().view().remaining());
    }

    @Test
    void firstModelWaitsTwentyTicksForAnotherHitEvenAfterReloading() {
        var data = SiegeData.load(battle(2), ZOMBIES);
        data.restoreEnemies(Map.of(Siege.Dimension.OVERWORLD, Set.of(ENEMY)), List.of());
        var hits = List.of(new CoreAttack(ENEMY, 0.5, 3.0, 0.5, part -> true));
        assertFalse(data.siege().strikeCore(40, hits, List.of()).isEmpty());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege();
        assertTrue(restored.strikeCore(40, hits, List.of()).isEmpty());
        assertTrue(restored.strikeCore(59, hits, List.of()).isEmpty());
        assertEquals(data.siege().view().orElseThrow().health(), restored.view().orElseThrow().health());
        assertFalse(restored.strikeCore(60, hits, List.of()).isEmpty());
        assertEquals(940, restored.view().orElseThrow().health());
    }

    @Test
    void aSavedDeathEndsOnlyOnceAndOldWaveEntitiesStayExpiredAcrossRestarts() {
        var data = SiegeData.load(battle(2), ZOMBIES);
        data.restoreEnemies(Map.of(Siege.Dimension.END, Set.of(ENEMY)), List.of());
        var wave = data.siege().battleId();
        assertTrue(data.siege().defenderDied(DEFENDER));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(Siege.Outcome.DEFEAT, restored.siege().finishBattle(List.of()));
        var after = SiegeData.load(restored.save(new CompoundTag(), null), ZOMBIES).siege();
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
        var before = SiegeData.load(tag, ZOMBIES);
        var active = SiegeData.load(before.save(new CompoundTag(), null), ZOMBIES);
        var assets = active.siege().view().orElseThrow().assets();
        assertEquals(200, assets.coins());
        assertTrue(assets.shop().contains("minecraft:iron_ingot"));
        assertEquals(1, assets.builderWorks().size());
        active.siege().defenderDied(DEFENDER);
        assertEquals(Siege.Outcome.DEFEAT, active.siege().finishBattle(List.of()));
        var saved = active.save(new CompoundTag(), null);
        var after = SiegeData.load(saved, ZOMBIES).siege();
        assertTrue(after.view().isEmpty());
        assertEquals(new Siege.History(5, 15, 200, 0, Set.of(), 1), after.history());
        assertTrue(after.pendingReturns().contains(DEFENDER));
        assertFalse(saved.contains("coins"));
        assertEquals(0, after.lastDefeat().orElseThrow().assets().earned());
        assertFalse(saved.contains("shop"));
        assertFalse(saved.contains("works"));
    }

    @Test
    void repairSavesHealthAndBalanceTogetherButNotPendingOffers() {
        var tag = battle(4);
        tag.putLong("coins", 12);
        var data = SiegeData.load(tag, ZOMBIES);
        var player = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var siege = data.siege();
        var center = siege.view().orElseThrow().center();
        siege.offerRepair(player, center, ENEMY, false).orElseThrow();
        assertEquals(CoreRepair.Result.REPAIRED,
                siege.repair(DEFENDER, ENEMY, CoreRepair.Payment.COINS, p -> fail(), List.of(player)));
        siege.offerRepair(player, center, DEFENDER, false).orElseThrow();
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES).siege();
        assertEquals(1000, restored.view().orElseThrow().health());
        assertEquals(2, restored.view().orElseThrow().assets().coins());
        assertTrue(restored.repairOffer(DEFENDER).isEmpty());
    }

    @Test
    void discoveringOlderEnemiesDoesNotLoseAnAlreadyOpenedRepair() {
        var data = SiegeData.load(battle(2), ZOMBIES);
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
        var data = SiegeData.load(battle(4), ZOMBIES);
        var player = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var online = List.of(player);
        var siege = data.siege();
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
        siege.deliver("minecraft:raw_iron", 3, online);
        var tag = data.save(new CompoundTag(), null);
        var stock = tag.getCompound("stock");
        var count = BigInteger.valueOf(Long.MAX_VALUE);
        stock.putByteArray("minecraft:cobblestone", count.toByteArray());
        var restored = SiegeData.load(tag, ZOMBIES);
        var active = restored.siege();
        active.openStorage(player, active.view().orElseThrow().center(), ENEMY);
        active.deliver("minecraft:cobblestone", 5, online);
        var copy = SiegeData.load(restored.save(new CompoundTag(), null), ZOMBIES).siege();
        assertEquals(Map.of("minecraft:raw_iron", BigInteger.valueOf(3),
                "minecraft:cobblestone", count.add(BigInteger.valueOf(5))), copy.view().orElseThrow().assets().stock());
        assertTrue(copy.storageAccess(DEFENDER).isEmpty());
    }

    private SiegeData placed() {
        var data = new SiegeData(ZOMBIES);
        placeCore(data);
        return data;
    }

    private void placeCore(SiegeData data) {
        var target = new Siege.Target(new Cell(15, 63, 42), new Cell(15, 62, 42));
        var player = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {});
        var site = new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        };
        finishRewards(data.siege(), List.of(player));
        assertEquals(Siege.Placement.PLACED, data.siege().placeCore(
                target, Siege.Dimension.OVERWORLD, true, target, site, List.of(player)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ordinaryDeathKeepsTheWorldsInventoryResultAcrossRestart(boolean keepInventory) {
        var data = placed();
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(keepInventory, null);
        var playerTag = new CompoundTag();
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
        playerTag.put("Inventory", rules.getBoolean(GameRules.RULE_KEEPINVENTORY)
                ? MiningRecoveryTest.inventory("iron_pickaxe", 1) : new ListTag());
        playerTag.putString("Dimension", "minecraft:overworld");
        assertFalse(siege.respawn(alive, List.of(alive)));
        assertEquals(before, notices.getLast().view());
        assertTrue(siege.disconnected(alive, List.of()));
        var saved = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var persisted = new CompoundTag();
        var restored = MiningWorlds.login(playerTag.copy(), saved, DEFENDER, persisted);
        assertFalse(saved.applyInventoryLoss(DEFENDER, persisted, () -> fail("ordinary respawn")));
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
    }

    @Test
    void onlyCombatInterceptsDeathBeforeVanillaSpawnsDrops() {
        var data = placed();
        var siege = data.siege();
        var builder = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, n -> {});
        var ally = new Participant(new UUID(4, 4), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var team = List.of(builder, ally);
        var ordinary = new LivingDeathEvent(null, null);
        assertFalse(SiegePlayers.interceptDeath(ordinary, siege, builder));
        assertFalse(ordinary.isCanceled());
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        var death = new LivingDeathEvent(null, null);
        assertTrue(SiegePlayers.interceptDeath(death, siege, builder));
        assertTrue(death.isCanceled());
        var repeat = new LivingDeathEvent(null, null);
        assertFalse(SiegePlayers.interceptDeath(repeat, siege, builder));
        assertTrue(repeat.isCanceled());
        assertTrue(siege.view().orElseThrow().watchOnly(DEFENDER));
        assertTrue(siege.view().orElseThrow().livingDefender(ally.id()));
        var pickup = new ItemEntityPickupEvent.Pre(null, null);
        SiegePlayers.checkPickup(pickup, siege, DEFENDER);
        assertEquals(TriState.FALSE, pickup.canPickup());
        var ordinaryPickup = new ItemEntityPickupEvent.Pre(null, null);
        SiegePlayers.checkPickup(ordinaryPickup, siege, ally.id());
        assertEquals(TriState.DEFAULT, ordinaryPickup.canPickup());
    }

    @Test
    void spectatorsKeepTheirOriginalModeUntilRevivalAndReceiveFreshFood() {
        var saved = new CompoundTag();
        var changes = new ArrayList<GameType>();
        var data = placed();
        var siege = data.siege();
        var team = List.of(new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, n -> {}),
                new Participant(new UUID(4, 4), Siege.Dimension.OVERWORLD, true, false, n -> {}));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.defenderDied(DEFENDER));
        var watching = siege.view().orElseThrow().watchOnly(DEFENDER);
        WaitingMode.sync(saved, GameType.ADVENTURE, watching, changes::add);
        var persisted = saved.copy();
        WaitingMode.sync(persisted, GameType.SPECTATOR, watching, changes::add);
        assertEquals(List.of(GameType.SPECTATOR), changes);
        WaitingMode.sync(persisted, GameType.SPECTATOR, false, changes::add);
        WaitingMode.sync(persisted, GameType.ADVENTURE, false, changes::add);
        assertEquals(List.of(GameType.SPECTATOR, GameType.ADVENTURE), changes);
        var hungry = new FoodData();
        hungry.setFoodLevel(2);
        hungry.setSaturation(0);
        hungry.addExhaustion(3);
        ObserverReturn.resetFood(hungry);
        var fresh = new FoodData();
        assertEquals(fresh.getFoodLevel(), hungry.getFoodLevel());
        assertEquals(fresh.getSaturationLevel(), hungry.getSaturationLevel());
        assertEquals(fresh.getExhaustionLevel(), hungry.getExhaustionLevel());
    }

    private final Participant defender = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Participant ally = new Participant(new UUID(4, 4), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final List<Participant> team = List.of(defender, ally);

    private SiegeData defendingAlone(CompoundTag observer) {
        var data = placed();
        var siege = data.siege();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.defenderDied(defender));
        data.recordObserver(DEFENDER, observer);
        return data;
    }

    private void lose(Siege siege) {
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(ally)));
    }

    private SiegeData missVictoryThenDefeat(SiegeData data) {
        var siege = data.siege();
        var solo = List.of(ally);
        clearWave(siege, solo);
        startSecondWave(siege, solo);
        lose(siege);
        return SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
    }

    private void startSecondWave(Siege siege, List<Participant> voters) {
        for (var voter : voters) assertTrue(siege.vote(1, voter.id(), WaveRewards.Bonus.CORE, voters, n -> fail()));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), voters));
    }

    private float login(SiegeData world, CompoundTag player, float health) {
        float[] actual = {health};
        MiningWorlds.redirect(new CompoundTag(), world, DEFENDER, player, () -> {});
        world.restoreCondition(DEFENDER, player, () -> actual[0], hp -> actual[0] = hp, () -> actual[0] = 20, () -> {});
        return actual[0];
    }

    private void loseCore(Siege siege) {
        loseCore(siege, List.of(ally));
    }

    private void loseCore(Siege siege, List<Participant> present) {
        var attacks = new ArrayList<CoreAttack>();
        assertTrue(siege.deploy(group -> {
            var id = new UUID(4, attacks.size() + 100);
            attacks.add(new CoreAttack(id, 15, 64, 42, p -> true));
            return id;
        }));
        for (int tick = 20; tick <= 10000 && !siege.view().orElseThrow().defeatPending(); tick += 20) {
            siege.strikeCore(tick, attacks, present);
        }
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(present));
    }

    private void returnAfterLoss(SiegeData data, CompoundTag player) {
        assertTrue(data.siege().returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        data.recordReturn(DEFENDER, player);
    }

    private CompoundTag beforeLoss(SiegeData data) {
        assertTrue(data.siege().advance(data.siege().view().orElseThrow().ticksLeft(), team));
        return data.save(new CompoundTag(), null);
    }

    private void fall(SiegeData data, CompoundTag player) {
        assertTrue(data.siege().defenderDied(defender));
        data.recordObserver(DEFENDER, player);
    }

    private SiegeData resume(CompoundTag snapshot, List<Participant> present) {
        var data = SiegeData.load(snapshot, ZOMBIES);
        assertTrue(data.siege().pauseIfNeeded(List.of()));
        assertTrue(data.siege().resume(ally.id(), data.siege().battleId(), present));
        return data;
    }

    private void loseAndReturn(SiegeData data, CompoundTag player, boolean transferred) {
        fall(data, player);
        lose(data.siege());
        assertEquals(20, login(data, player, 1));
        if (transferred) returnAfterLoss(data, player);
    }

    @ParameterizedTest
    @ValueSource(strings = {"first", "afterHealth", "afterReturn", "missedWave"})
    void defeatWhenAPlayerSavedTheirDeathAndTheCoreWasLostBeforeTheyRejoined(String previous) {
        var data = placed();
        var before = beforeLoss(data);
        var player = new CompoundTag();
        if (previous.startsWith("after")) {
            loseAndReturn(data, player, previous.equals("afterReturn"));
            data = resume(before, team);
            assertEquals(17, login(data, player, 17));
            if (previous.equals("afterHealth")) {
                assertFalse(data.siege().defenderDied(defender));
                returnAfterLoss(data, player);
            }
        }
        fall(data, player);
        assertFalse(data.siege().disconnected(defender, List.of(ally)));
        var restored = resume(before, List.of(ally));
        if (previous.equals("missedWave")) {
            clearWave(restored.siege(), List.of(ally));
            startSecondWave(restored.siege(), List.of(ally));
        }
        loseCore(restored.siege());
        var lostWorld = restored.save(new CompoundTag(), null);
        var after = SiegeData.load(lostWorld, ZOMBIES);
        MiningWorlds.login(new CompoundTag(), after, DEFENDER, player);
        assertEquals(20, login(after, player, 1));
        assertTrue(after.siege().pendingReturns().contains(DEFENDER));
        assertFalse(after.siege().returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> false));
        after = SiegeData.load(lostWorld, ZOMBIES);
        player = player.copy();
        MiningWorlds.login(new CompoundTag(), after, DEFENDER, player);
        assertEquals(14, login(after, player, 14));
        assertTrue(after.siege().pendingReturns().contains(DEFENDER));
        returnAfterLoss(after, player);
        var reloaded = SiegeData.load(after.save(new CompoundTag(), null), ZOMBIES);
        MiningWorlds.login(new CompoundTag(), reloaded, DEFENDER, player);
        assertEquals(16, login(reloaded, player, 16));
        assertFalse(reloaded.siege().pendingReturns().contains(DEFENDER));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void defeatThenVictoryAndANewDeathWhenReplayingTheOriginalBattle(boolean rebuilt) {
        var data = placed();
        var before = beforeLoss(data);
        var player = new CompoundTag();
        loseAndReturn(data, player, true);
        if (rebuilt) {
            assertTrue(data.siege().returnAfterDefeat(ally.id(), null, new Cell(1, 64, 0),
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
            assertTrue(data.siege().renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
            placeCore(data);
            assertTrue(data.siege().advance(data.siege().view().orElseThrow().ticksLeft(), team));
        } else {
            data = resume(before, team);
            assertEquals(17, login(data, player, 17));
        }
        fall(data, player);
        clearWave(data.siege(), team);
        revive(data, player);

        var replay = resume(before, team);
        assertEquals(15, login(replay, player, 15));
        var living = player.copy();
        fall(replay, player);
        if (rebuilt) {
            lose(replay.siege());
            var after = SiegeData.load(replay.save(new CompoundTag(), null), ZOMBIES);
            MiningWorlds.login(new CompoundTag(), after, DEFENDER, living);
            assertTrue(after.siege().pendingReturns().contains(DEFENDER));
            assertEquals(20, login(after, living, 15));
        } else {
            var after = resume(replay.save(new CompoundTag(), null), List.of(ally));
            assertEquals(1, login(after, living, 15));
            clearWave(after.siege(), team);
            assertEquals(1, login(after, living, 1));
            revive(after, living);
            assertTrue(after.siege().openVote(team));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"both", "player", "world", "defeat"})
    void defeatAfterAnotherActualDeathInAReplayedBattleRestoresTheObserverAgain(String savedFirst) {
        var data = placed();
        var player = new CompoundTag();
        var before = beforeLoss(data);
        loseAndReturn(data, player, true);
        var replay = SiegeData.load(before, ZOMBIES);
        assertEquals(17, login(replay, player, 17));
        var living = player.copy();
        fall(replay, player);
        replay = SiegeData.load(savedFirst.equals("player") ? before : replay.save(new CompoundTag(), null), ZOMBIES);
        if (savedFirst.equals("world")) player = living;
        assertEquals(1, login(replay, player, savedFirst.equals("world") ? 17 : 1));
        lose(replay.siege());
        replay = SiegeData.load(replay.save(new CompoundTag(), null), ZOMBIES);
        if (savedFirst.equals("defeat")) player = living;
        MiningWorlds.login(new CompoundTag(), replay, DEFENDER, player);
        assertEquals(20, login(replay, player, savedFirst.equals("defeat") ? 17 : 1));
        assertTrue(replay.siege().pendingReturns().contains(DEFENDER));
        returnAfterLoss(replay, player);
        MiningWorlds.login(new CompoundTag(), replay, DEFENDER, player);
        assertFalse(replay.siege().pendingReturns().contains(DEFENDER));
        assertEquals(16, login(replay, player.copy(), 16));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void defeatAfterWorldSavedReturnChecksPlayerReceiptEvenIfAbsent(boolean leftDuringBattle) {
        var player = new CompoundTag();
        var before = player.copy();
        var data = defendingAlone(player);
        var fallen = player.copy();
        var siege = data.siege();
        clearWave(siege, team);
        revive(data, player);
        assertTrue(siege.openVote(team));
        var solo = List.of(ally);
        var voters = leftDuringBattle ? team : solo;
        startSecondWave(siege, voters);
        var secondWave = data.save(new CompoundTag(), null);
        data = SiegeData.load(secondWave, ZOMBIES);
        siege = data.siege();
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.resume(ally.id(), siege.battleId(), solo));
        loseCore(siege);
        var after = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(13, login(after, player, 13));
        assertEquals(20, login(after, fallen, 1));
        assertEquals(20, login(after, before, 14));
        assertEquals(8, login(after, before.copy(), 8));

        if (leftDuringBattle) after.recordReturn(DEFENDER, player);
        var replay = SiegeData.load(secondWave, ZOMBIES);
        assertTrue(replay.siege().pauseIfNeeded(List.of()));
        MiningWorlds.login(new CompoundTag(), replay, DEFENDER, player);
        assertEquals(13, login(replay, player, 13));
        var expected = leftDuringBattle ? Siege.Admission.DEFENDER : Siege.Admission.WAITING;
        assertEquals(expected, replay.siege().view().orElseThrow().admission(DEFENDER));
        assertTrue(replay.siege().resume(ally.id(), replay.siege().battleId(), voters));
        assertEquals(13, login(replay, player.copy(), 13));
        assertFalse(replay.siege().revive(DEFENDER, new Cell(0, 64, 0),
                p -> fail("already returned in wave one"), c -> fail(), p -> fail()));
    }

    @Test
    void defeatAlreadyRestoredAlsoSupersedesAnEarlierPendingVictory() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var earlier = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        lose(data.siege());
        assertEquals(20, login(data, player, 1));
        returnAfterLoss(data, player);
        assertEquals(1, login(earlier, player, 17));
        clearWave(earlier.siege(), team);
        assertEquals(17, login(earlier, player, 1));
        assertFalse(earlier.siege().revive(DEFENDER, new Cell(0, 64, 0), p -> fail(), c -> fail(), p -> fail()));
        assertTrue(earlier.siege().openVote(team));
        var restored = SiegeData.load(earlier.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(15, login(restored, player.copy(), 15));
        assertEquals(Siege.Admission.VOTER, restored.siege().view().orElseThrow().admission(DEFENDER));
    }

    @Test
    void defeatReplayedAfterRespawnRestoresTheSavedWoundWithoutAnotherHeal() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var earlier = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        lose(data.siege());
        assertEquals(20, login(data, player, 1));
        data.recordReturn(DEFENDER, player);
        assertEquals(1, login(earlier, player, 17));
        lose(earlier.siege());
        assertEquals(17, login(earlier, player, 1));
        assertFalse(earlier.siege().pendingReturns().contains(DEFENDER));
        assertEquals(15, login(earlier, player.copy(), 15));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void defeatAfterMissedVictoryRestoresEvenThePlayerSavedBeforeFalling(boolean savedBeforeDeath) {
        var player = new CompoundTag();
        var before = player.copy();
        var original = defendingAlone(player);
        assertFalse(original.siege().disconnected(defender, List.of(ally)));
        var after = missVictoryThenDefeat(original);
        if (savedBeforeDeath) player = before;
        MiningWorlds.login(new CompoundTag(), after, DEFENDER, player);
        assertEquals(20, login(after, player, savedBeforeDeath ? 14 : 1));
        assertTrue(after.siege().pendingReturns().contains(DEFENDER));
        returnAfterLoss(after, player);
        assertEquals(9, login(after, player.copy(), 9));
        assertFalse(after.siege().pendingReturns().contains(DEFENDER));
    }

    @Test
    void defeatAfterASecondFallOverridesTheTransferBeforeThatFall() {
        var data = placed();
        var player = new CompoundTag();
        var before = beforeLoss(data);
        loseAndReturn(data, player, false);
        var replay = resume(before, team);
        assertEquals(20, login(replay, player, 20));
        returnAfterLoss(replay, player);
        var living = player.copy();
        fall(replay, player);
        assertFalse(replay.siege().disconnected(defender, List.of(ally)));
        var after = missVictoryThenDefeat(resume(replay.save(new CompoundTag(), null), List.of(ally)));
        checkSecondFall(after, living);
    }

    @Test
    void defeatAfterASecondFallRecordedBeforeSeparateDeathHistory() throws IOException {
        // Same sequence as above, both files written by a6a9305.
        checkSecondFall(SiegeData.load(formatFive("a6a9305/world.nbt"), ZOMBIES), formatFive("a6a9305/player.nbt"));
    }

    private void checkSecondFall(SiegeData after, CompoundTag living) {
        MiningWorlds.login(new CompoundTag(), after, DEFENDER, living);
        assertEquals(20, login(after, living, 17));
        assertTrue(after.siege().awaitingSafeReturn(DEFENDER));
        returnAfterLoss(after, living);
        assertEquals(12, login(after, living.copy(), 12));
        assertFalse(after.siege().awaitingSafeReturn(DEFENDER));
    }

    @ParameterizedTest
    @ValueSource(strings = {"current", "3b52c61", "05f1de7"})
    void defeatPendingOnlyOnThePlayerSurvivesRestartBeforeTheWorldRecordedTheLoss(String version) throws IOException {
        var data = placed();
        var player = new CompoundTag();
        var before = beforeLoss(data);
        fall(data, player);
        var watching = data.save(new CompoundTag(), null);
        lose(data.siege());
        assertEquals(20, login(data, player, 1));
        if (!version.equals("current")) player = formatFive(version + "/pending.nbt");
        for (var world : List.of(watching, before)) {
            var replay = resume(world, List.of(ally));
            var saved = player.copy();
            MiningWorlds.login(new CompoundTag(), replay, DEFENDER, saved);
            assertTrue(replay.siege().awaitingSafeReturn(DEFENDER));
            var hp = login(replay, saved, 20);
            assertTrue(replay.siege().watchOnly(DEFENDER));
            if (world == watching) {
                assertFalse(replay.siege().returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                        p -> fail("the defender is still watching this battle"), () -> fail(), p -> fail()));
            }
            clearWave(replay.siege(), team);
            assertEquals(20, login(replay, saved, hp));
            assertTrue(replay.siege().awaitingSafeReturn(DEFENDER));
            assertEquals(Siege.Stage.RETURNING, replay.siege().view().orElseThrow().stage());
            assertFalse(replay.siege().openVote(team));
            returnAfterLoss(replay, saved);
            assertTrue(replay.siege().openVote(team));
            assertFalse(replay.siege().watchOnly(DEFENDER));
            assertEquals(16, login(replay, saved, 16));
            assertFalse(replay.siege().awaitingSafeReturn(DEFENDER));
            startSecondWave(replay.siege(), team);
            loseCore(replay.siege());
            var later = SiegeData.load(replay.save(new CompoundTag(), null), ZOMBIES);
            MiningWorlds.login(new CompoundTag(), later, DEFENDER, saved);
            assertEquals(16, login(later, saved, 16));
            assertTrue(later.siege().awaitingSafeReturn(DEFENDER));
            returnAfterLoss(later, saved);
            assertEquals(12, login(later, saved.copy(), 12));
            assertFalse(later.siege().awaitingSafeReturn(DEFENDER));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"3b52c61", "05f1de7"})
    void defeatAfterUpgradingBeforeTheFirstCoreRequiresTheNextTransfer(String version) throws IOException {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var player = formatFive(version + "/pending.nbt");
        MiningWorlds.login(new CompoundTag(), data, DEFENDER, player);
        assertEquals(20, login(data, player, 20));
        returnAfterLoss(data, player);
        placeCore(data);
        beforeLoss(data);
        clearWave(siege, team);
        startSecondWave(siege, team);
        var health = new ArrayList<Float>();
        var online = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notice -> {
            if (notice.announcement()) SiegePlayers.beforeAnnouncement(notice.view(), DEFENDER, () -> {}, () -> {},
                    () -> health.add(login(data, player, 16)));
        });
        loseCore(siege, List.of(online, ally));
        assertEquals(List.of(16f), health);
        assertTrue(siege.awaitingSafeReturn(DEFENDER));
        returnAfterLoss(data, player);
        assertEquals(12, login(data, player.copy(), 12));
        assertFalse(siege.awaitingSafeReturn(DEFENDER));
    }

    @Test
    void defeatAfterUpgradingDuringPreparationStillRequiresTheNextTransfer() throws IOException {
        var data = defendingAlone(new CompoundTag());
        var watching = data.save(new CompoundTag(), null);
        var player = formatFive("05f1de7/pending.nbt");

        var solo = List.of(ally);
        var replay = resume(watching, solo);
        var siege = replay.siege();
        clearWave(siege, solo);
        assertTrue(siege.vote(1, ally.id(), WaveRewards.Bonus.CORE, solo, n -> fail()));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
        assertEquals(20, login(replay, player, 20));
        returnAfterLoss(replay, player);
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        loseCore(siege);
        var after = SiegeData.load(replay.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(16, login(after, player, 16));
        assertTrue(after.siege().awaitingSafeReturn(DEFENDER));
    }

    @Test
    void defeatPendingOnlyOnThePlayerBlocksVotingUntilAnActualArrival() {
        var data = placed();
        var before = beforeLoss(data);
        var player = new CompoundTag();
        loseAndReturn(data, player, false);
        var replay = resume(before, List.of(ally));
        var siege = replay.siege();
        clearWave(siege, List.of(ally));
        assertEquals(20, login(replay, player, 20));
        assertTrue(siege.watchOnly(DEFENDER));
        assertFalse(siege.vote(1, DEFENDER, WaveRewards.Bonus.CORE, team, n -> fail()));
        assertTrue(siege.vote(1, ally.id(), WaveRewards.Bonus.HEART, team, n -> fail()));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
        returnAfterLoss(replay, player);
        assertFalse(siege.watchOnly(DEFENDER));
    }

    @Test
    void defeatPendingAfterTwoMissedLossesStillAppliesWithTheFirstWorldRecord() {
        var player = new CompoundTag();
        var data = missVictoryThenDefeat(defendingAlone(player));
        var firstLoss = data.save(new CompoundTag(), null);
        var siege = data.siege();
        assertTrue(siege.returnAfterDefeat(ally.id(), null, new Cell(1, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        placeCore(data);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(ally)));
        lose(siege);
        assertEquals(20, login(data, player, 1));
        assertFalse(siege.returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> false));
        var restored = SiegeData.load(firstLoss, ZOMBIES);
        assertEquals(16, login(restored, player, 16));
        assertTrue(restored.siege().awaitingSafeReturn(DEFENDER));
        returnAfterLoss(restored, player);
        assertFalse(restored.siege().watchOnly(DEFENDER));
    }

    @Test
    void defeatAfterLateDiscoveryOfADeathRestoresItEvenIfTheOlderPlayerFileIsLoadedAgain() {
        var data = placed();
        var player = new CompoundTag();
        var before = beforeLoss(data);
        loseAndReturn(data, player, true);
        var replay = resume(before, team);
        assertEquals(17, login(replay, player, 17));
        var living = player.copy();
        fall(replay, player);
        var past = resume(before, List.of(ally));
        loseCore(past.siege());
        assertEquals(20, login(past, player, 1));
        var restored = SiegeData.load(past.save(new CompoundTag(), null), ZOMBIES);
        MiningWorlds.login(new CompoundTag(), restored, DEFENDER, living);
        assertTrue(restored.siege().awaitingSafeReturn(DEFENDER));
        assertEquals(20, login(restored, living, 17));
    }

    @Test
    void defeatAfterMissingTheLastBattleDoesNotMoveSomeoneWhoHadAlreadyReturned() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var earlier = player.copy();
        clearWave(data.siege(), team);
        revive(data, player);
        assertTrue(data.siege().openVote(team));
        startSecondWave(data.siege(), List.of(ally));
        loseCore(data.siege());
        assertEquals(20, login(data, earlier, 1));
        assertTrue(data.siege().awaitingSafeReturn(DEFENDER));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        MiningWorlds.login(new CompoundTag(), restored, DEFENDER, player);
        assertEquals(13, login(restored, player, 13));
        assertFalse(restored.siege().awaitingSafeReturn(DEFENDER));
    }

    @Test
    void defeatAnnouncedDuringACancelledRevivalKeepsTheObserverUntilLanding() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var siege = data.siege();
        var solo = List.of(ally);
        clearWave(siege, solo);
        startSecondWave(siege, solo);
        assertEquals(1, login(data, player, 1));
        assertFalse(siege.revive(DEFENDER, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), c -> fail(), p -> false));
        var modes = finishWithObserver(data, player, 20);
        assertTrue(siege.awaitingSafeReturn(DEFENDER));
        assertFalse(siege.returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> false));
        assertEquals(List.of(GameType.SPECTATOR), modes);
        returnAfterLoss(data, player);
        WaitingMode.sync(player.getCompound(Player.PERSISTED_NBT_TAG), GameType.SPECTATOR, siege.watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR, GameType.SURVIVAL), modes);
    }

    @Test
    void defeatAlreadyTransferredRestoresSurvivalOnTheAnnouncement() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var earlier = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        lose(data.siege());
        assertEquals(20, login(data, player, 1));
        returnAfterLoss(data, player);
        assertEquals(1, login(earlier, player, 17));
        var modes = finishWithObserver(earlier, player, 17);
        assertFalse(earlier.siege().awaitingSafeReturn(DEFENDER));
        assertEquals(List.of(GameType.SPECTATOR, GameType.SURVIVAL), modes);
    }

    private List<GameType> finishWithObserver(SiegeData data, CompoundTag player, float expectedHealth) {
        var siege = data.siege();
        var modes = new ArrayList<GameType>();
        var persisted = player.getCompound(Player.PERSISTED_NBT_TAG);
        WaitingMode.sync(persisted, GameType.SURVIVAL, siege.watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR), modes);
        var online = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, true, notice -> {
            assertTrue(notice.announcement());
            assertEquals(Siege.Stage.DEFEAT, notice.view().stage());
            SiegePlayers.beforeAnnouncement(notice.view(), DEFENDER,
                    () -> WaitingMode.sync(persisted, modes.getLast(), siege.watchOnly(DEFENDER), modes::add),
                    () -> {}, () -> assertEquals(expectedHealth, login(data, player, 1)));
        });
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(online, ally)));
        return modes;
    }

    @Test
    void defeatKeepsObserverModeUntilSafeArrivalEvenAfterAnotherCoreIsPlaced() {
        var player = new CompoundTag();
        var data = missVictoryThenDefeat(defendingAlone(player));
        var siege = data.siege();
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
        placeCore(data);
        assertTrue(siege.pauseIfNeeded(List.of()));
        MiningWorlds.login(new CompoundTag(), data, DEFENDER, player);
        assertEquals(20, login(data, player, 1));
        var persisted = player.getCompound(Player.PERSISTED_NBT_TAG);
        var modes = new ArrayList<GameType>();
        WaitingMode.sync(persisted, GameType.SURVIVAL, siege.watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR), modes);
        var waiting = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, true, n -> {});
        assertTrue(siege.resume(DEFENDER, siege.battleId(), List.of(waiting)));
        assertFalse(siege.ready(DEFENDER, siege.battleId(), true, List.of(waiting)));
        var pickup = new ItemEntityPickupEvent.Pre(null, null);
        SiegePlayers.checkPickup(pickup, siege, DEFENDER);
        assertEquals(TriState.FALSE, pickup.canPickup());
        var death = new LivingDeathEvent(null, null);
        assertFalse(SiegePlayers.interceptDeath(death, siege, waiting));
        assertTrue(death.isCanceled());
        assertFalse(siege.returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> false));
        WaitingMode.sync(persisted, GameType.SPECTATOR, siege.watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR), modes);
        returnAfterLoss(data, player);
        WaitingMode.sync(persisted, GameType.SPECTATOR, siege.watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR, GameType.SURVIVAL), modes);
        var restored = new ItemEntityPickupEvent.Pre(null, null);
        SiegePlayers.checkPickup(restored, siege, DEFENDER);
        assertEquals(TriState.DEFAULT, restored.canPickup());
        assertTrue(siege.ready(DEFENDER, siege.battleId(), true, List.of(defender)));
    }

    @Test
    void defeatAfterReplayedVictoryPreservesHealthFromAnAlreadyCompletedReturn() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var before = data.save(new CompoundTag(), null);
        clearWave(data.siege(), team);
        revive(data, player);
        var earlier = SiegeData.load(before, ZOMBIES);
        assertEquals(1, login(earlier, player, 13));
        var after = missVictoryThenDefeat(earlier);
        assertEquals(13, login(after, player, 1));
        assertEquals(10, login(after, player.copy(), 10));
    }

    private CompoundTag formatFive(String file) throws IOException {
        try (var input = new DataInputStream(getClass().getResourceAsStream("format5/" + file))) {
            return NbtIo.read(input);
        }
    }

    @Test
    void defeatOfAnotherPlayerDoesNotRequireMovingAVictorFromEarlyFormatFive() throws IOException {
        // 3b52c61 persisted a mandatory return for a player who missed the final battle.
        var data = SiegeData.load(formatFive("3b52c61/world.nbt"), ZOMBIES);
        var player = formatFive("3b52c61/player.nbt");
        assertEquals(Set.of(ally.id()), data.siege().lastDefeat().orElseThrow().defenders());
        MiningWorlds.login(new CompoundTag(), data, DEFENDER, player);
        assertEquals(13, login(data, player, 13));
        assertEquals(Set.of(ally.id()), data.siege().pendingReturns());
    }

    @Test
    void defeatFromAnOlderFormatFiveWorldStillRestoresTheObserverAfterRebuilding() throws IOException {
        // Generated with 392160d. The player quit after dying, the ally lost and rebuilt.
        var player = formatFive("player.nbt");
        var rebuilt = formatFive("world.nbt");
        assertEquals(5, rebuilt.getInt("format"));
        assertFalse(rebuilt.contains("lastDefeat"));
        var after = SiegeData.load(rebuilt, ZOMBIES);
        assertEquals(20, login(after, player, 1));
        assertEquals(12, login(after, player.copy(), 12));
    }

    @Test
    void aCompletedReturnSurvivesLoadingTheBattleBeforeVictory() {
        var player = new CompoundTag();
        var data = defendingAlone(player);
        var original = data.siege();
        var beforeVictory = data.save(new CompoundTag(), null);
        clearWave(original, team);
        revive(data, player);
        var recovered = SiegeData.load(beforeVictory, ZOMBIES);
        var health = new ArrayList<Float>();
        recovered.restoreObserver(DEFENDER, player, 13f, health::add);
        assertEquals(List.of(1f), health);
        player = player.copy();
        recovered.restoreObserver(DEFENDER, player, 1f, health::add);
        assertEquals(Siege.Admission.OBSERVER, recovered.siege().view().orElseThrow().admission(DEFENDER));
        clearWave(recovered.siege(), team);
        recovered.restoreObserver(DEFENDER, player, 1f, health::add);
        recovered.restoreObserver(DEFENDER, player, 12f, health::add);
        assertEquals(List.of(1f, 1f, 13f), health);
        assertFalse(recovered.siege().revive(DEFENDER, new Cell(0, 64, 0), p -> fail("already returned"), c -> fail(), p -> fail()));
        assertTrue(recovered.siege().openVote(team));
    }

    @Test
    void defeatOfTheLastAllyRestoresTheObserverWithAnOlderPlayerRecord() {
        var beforeDeath = new CompoundTag();
        var data = defendingAlone(beforeDeath.copy());
        var original = data.siege();
        assertTrue(original.pauseIfNeeded(List.of()));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var siege = restored.siege();
        var player = beforeDeath.copy();
        restored.settleObserverLoss(DEFENDER, player, () -> fail("no outcome yet"));
        var health = new ArrayList<Float>();
        restored.restoreObserver(DEFENDER, player, 14f, health::add);
        assertEquals(List.of(1f), health);
        restored.restoreObserver(ally.id(), new CompoundTag(), 14f, hp -> fail("living ally"));
        assertEquals(Siege.Admission.OBSERVER, siege.view().orElseThrow().admission(DEFENDER));
        assertTrue(siege.resume(ally.id(), siege.battleId(), team));
        assertTrue(siege.defenderDied(ally));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        var conditions = new ArrayList<UUID>();
        restored.settleObserverLoss(DEFENDER, player, () -> conditions.add(DEFENDER));
        restored.settleObserverLoss(DEFENDER, player.copy(), () -> fail("already restored"));
        assertEquals(List.of(DEFENDER), conditions);
        var missed = SiegeData.load(restored.save(new CompoundTag(), null), ZOMBIES);
        missed.settleObserverLoss(DEFENDER, beforeDeath, () -> conditions.add(DEFENDER));
        missed.settleObserverLoss(DEFENDER, beforeDeath.copy(), () -> fail("already applied on login"));
        assertEquals(List.of(DEFENDER, DEFENDER), conditions);
    }

    @Test
    void defeatRestoresOnlyTheFallenPlayersConditionOnceEvenOnRelog() {
        var saved = battle(4);
        var ally = new UUID(3, 5);
        saved.getList("defenders", Tag.TAG_INT_ARRAY).add(NbtUtils.createUUID(ally));
        saved.putDouble("health", 0.1);
        saved.put("enemies", new ListTag());
        saved.getList("enemies", Tag.TAG_INT_ARRAY).add(NbtUtils.createUUID(ENEMY));
        var data = SiegeData.load(saved, ZOMBIES);
        var siege = data.siege();
        var dead = new CompoundTag();
        var living = new CompoundTag();
        assertTrue(siege.defenderDied(DEFENDER));
        data.recordObserver(DEFENDER, dead);
        var conditions = new ArrayList<UUID>();
        data.settleObserverLoss(DEFENDER, dead, () -> fail("the battle is not over"));
        assertFalse(siege.strikeCore(20, List.of(new CoreAttack(ENEMY, 0.5, 1, 0.5, p -> true)), List.of()).isEmpty());
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of()));
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        restored.settleObserverLoss(DEFENDER, dead, () -> conditions.add(DEFENDER));
        restored.settleObserverLoss(ally, living, () -> conditions.add(ally));
        restored.settleObserverLoss(DEFENDER, dead.copy(), () -> fail("already restored"));
        assertEquals(List.of(DEFENDER), conditions);
    }

    private void clearWave(Siege siege, List<Participant> team) {
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(4, enemies.size()));
            return enemies.getLast();
        }));
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
    }

    private void revive(SiegeData data, CompoundTag player) {
        var siege = data.siege();
        var pending = siege.view().orElseThrow().revivals().get(DEFENDER);
        assertNotNull(pending);
        assertTrue(siege.revive(DEFENDER, new Cell(0, 64, 0), p -> new ReturnPoint.Landing(true, 0, true, false),
                origin -> fail(), p -> true));
        data.recordRevival(DEFENDER, pending, player);
    }

    @Test
    void pendingReturnFromFormatFiveCannotOverrideCurrentDeathWhilePaused() {
        var world = battle(5);
        world.putLong("battleId", 2);
        world.putBoolean("paused", true);
        var ally = new Participant(new UUID(4, 4), Siege.Dimension.OVERWORLD, true, false, n -> {});
        world.getList("defenders", Tag.TAG_INT_ARRAY).add(NbtUtils.createUUID(ally.id()));
        var fallen = new ListTag();
        fallen.add(NbtUtils.createUUID(DEFENDER));
        world.put("fallen", fallen);
        var stale = new CompoundTag();
        stale.putUUID("player", DEFENDER);
        stale.putLong("battle", 1);
        var pending = new ListTag();
        pending.add(stale);
        world.put("revivals", pending);
        var siege = SiegeData.load(world, ZOMBIES).siege();
        assertTrue(siege.resume(ally.id(), 2, List.of(ally)));
        assertFalse(siege.revive(DEFENDER, new Cell(0, 64, 0), p -> fail("before victory"), c -> fail(), p -> fail()));
        assertEquals(Siege.Admission.OBSERVER, siege.view().orElseThrow().admission(DEFENDER));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(List.of(ally)));
        assertEquals(2, siege.view().orElseThrow().revivals().get(DEFENDER).battle());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void previousRemainderIsAvailableOnceAfterTwoVictoriesWithAnOlderPlayerRecord(boolean beforeFirstReturn) {
        var data = placed();
        var player = new CompoundTag();
        var firstDeath = new CompoundTag();
        var coal = MiningRecoveryTest.inventory("coal", 7).getCompound(0);
        var received = new ArrayList<CompoundTag>();
        for (long battleId = 1; battleId <= 2; battleId++) {
            assertTrue(data.siege().advance(data.siege().view().orElseThrow().ticksLeft(), team));
            var previous = player.copy();
            assertTrue(data.siege().defenderDied(DEFENDER));
            data.recordObserver(DEFENDER, player);
            var saved = player.getCompound(Player.PERSISTED_NBT_TAG);
            if (battleId == 1) {
                ObserverItems.hold(saved, coal);
                firstDeath = player.copy();
            }
            assertFalse(data.canClaimItems(saved));
            if (battleId == 2) {
                player = beforeFirstReturn ? firstDeath : previous;
                data = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
                data.reconcileRevival(DEFENDER, player);
                assertEquals(Siege.Admission.OBSERVER, data.siege().view().orElseThrow().admission(DEFENDER));
                assertFalse(data.siege().revive(DEFENDER, new Cell(0, 64, 0), p -> fail(), c -> fail(), p -> fail()));
            }
            clearWave(data.siege(), List.of(ally));
            var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
            restored.reconcileRevival(DEFENDER, player);
            var siege = restored.siege();
            var pending = siege.view().orElseThrow().revivals().get(DEFENDER);
            assertEquals(battleId, pending.battle());
            revive(restored, player);
            player = player.copy();
            restored.reconcileRevival(DEFENDER, player);
            assertFalse(siege.view().orElseThrow().watchOnly(DEFENDER));
            var held = player.getCompound(Player.PERSISTED_NBT_TAG);
            assertTrue(restored.canClaimItems(held));
            if (battleId == 1) {
                ObserverItems.deliver(held, item -> item);
                assertTrue(siege.vote(1, DEFENDER, WaveRewards.Bonus.HEART, team, n -> fail()));
                assertTrue(siege.vote(1, ally.id(), WaveRewards.Bonus.HEART, team, n -> fail()));
                assertTrue(siege.renewMine(Set.of(), List.of(), n -> MiningRecoveryTest.readyPlatform(new Cell(0, 85, 0))));
                data = restored;
            } else ObserverItems.deliver(held, item -> {
                received.add(item);
                return null;
            });
        }
        assertEquals(List.of(coal), received);
        ObserverItems.deliver(player.copy().getCompound(Player.PERSISTED_NBT_TAG), item -> fail("duplicate"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void playerSavedWhileWatchingReturnsSafelyWhenTheWorldPredatesTheCore(boolean rebuildBeforeLanding) {
        var original = new SiegeData(ZOMBIES);
        var emptyWorld = original.save(new CompoundTag(), null);
        placeCore(original);
        var siege = original.siege();
        for (var member : team) assertTrue(siege.ready(member.id(), siege.battleId(), true, team));
        var player = new CompoundTag();
        fall(original, player);
        var held = player.getCompound(Player.PERSISTED_NBT_TAG);
        var coal = MiningRecoveryTest.inventory("coal", 4).getCompound(0);
        ObserverItems.hold(held, coal);
        var modes = new ArrayList<GameType>();
        WaitingMode.sync(held, GameType.SURVIVAL, true, modes::add);
        assertFalse(siege.disconnected(defender, List.of(ally)));

        var recovery = SiegeData.load(emptyWorld, ZOMBIES);
        player = player.copy();
        MiningWorlds.login(new CompoundTag(), recovery, DEFENDER, player);
        assertTrue(recovery.siege().awaitingSafeReturn(DEFENDER));
        assertEquals(20, login(recovery, player, 1));
        held = player.getCompound(Player.PERSISTED_NBT_TAG);
        WaitingMode.sync(held, modes.getLast(), recovery.siege().watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR), modes);
        assertFalse(recovery.canClaimItems(held));
        assertFalse(recovery.siege().returnAfterDefeat(DEFENDER, null, new Cell(0, 64, 0),
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> false));
        if (rebuildBeforeLanding) placeCore(recovery);

        var restored = SiegeData.load(recovery.save(new CompoundTag(), null), ZOMBIES);
        player = player.copy();
        assertEquals(16, login(restored, player, 16));
        assertTrue(restored.siege().watchOnly(DEFENDER));
        returnAfterLoss(restored, player);
        held = player.getCompound(Player.PERSISTED_NBT_TAG);
        WaitingMode.sync(held, modes.getLast(), restored.siege().watchOnly(DEFENDER), modes::add);
        assertEquals(List.of(GameType.SPECTATOR, GameType.SURVIVAL), modes);
        assertTrue(restored.canClaimItems(held));
        var items = new ArrayList<CompoundTag>();
        ObserverItems.deliver(held, item -> {
            items.add(item);
            return null;
        });
        assertEquals(List.of(coal), items);
        assertEquals(0, restored.siege().history().defeats());
        if (!rebuildBeforeLanding) placeCore(restored);
        beforeLoss(restored);
        assertFalse(restored.siege().disconnected(defender, List.of(ally)));
        assertEquals(15, login(restored, player, 15));
        assertFalse(restored.siege().watchOnly(DEFENDER));
        assertEquals(Siege.Admission.DEFENDER, restored.siege().view().orElseThrow().admission(DEFENDER));
        ObserverItems.deliver(held, item -> fail("duplicate cursor"));
        fall(restored, player);
        clearWave(restored.siege(), team);
        assertEquals(Siege.Stage.RETURNING, restored.siege().view().orElseThrow().stage());
        revive(restored, player);
        assertTrue(restored.siege().openVote(team));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void playerSavedBeforeOrAfterLandingCanRecoverWhenOnlyOneRecordIsCurrent(boolean playerAhead) {
        var player = new CompoundTag();
        defendingAlone(player);
        var fallen = player.copy();
        var recovery = new SiegeData(ZOMBIES);
        assertEquals(20, login(recovery, player, 1));
        returnAfterLoss(recovery, player);
        var earlier = (playerAhead ? new SiegeData(ZOMBIES) : recovery).save(new CompoundTag(), null);
        var restored = SiegeData.load(earlier, ZOMBIES);
        if (playerAhead) {
            assertEquals(13, login(restored, player, 13));
            assertFalse(restored.siege().watchOnly(DEFENDER));
        }
        placeCore(restored);
        beforeLoss(restored);
        var after = resume(restored.save(new CompoundTag(), null), List.of(ally));
        if (!playerAhead) {
            assertEquals(1, login(after, fallen, 1));
            assertEquals(Siege.Admission.RETURNING, after.siege().view().orElseThrow().admission(DEFENDER));
            revive(after, fallen);
            player = fallen;
        }
        assertEquals(15, login(after, player, 15));
        assertEquals(Siege.Admission.DEFENDER, after.siege().view().orElseThrow().admission(DEFENDER));
        fall(after, player);
        assertEquals(1, login(after, player, 1));
        assertEquals(Siege.Admission.OBSERVER, after.siege().view().orElseThrow().admission(DEFENDER));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void playerSavedInTheNextBattleCanRecoverOnAnOlderPreparationBeforeFightingAgain(boolean stalePlayer) {
        var data = placed();
        var siege = data.siege();
        var before = data.save(new CompoundTag(), null);
        var tag = new CompoundTag();
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.defenderDied(defender));
        data.recordObserver(DEFENDER, tag);
        var firstDeath = tag.copy();
        var restored = SiegeData.load(before, ZOMBIES);
        restored.reconcileRevival(DEFENDER, tag);
        var pendingRollback = restored.save(new CompoundTag(), null);
        restored = SiegeData.load(pendingRollback, ZOMBIES);
        var game = restored.siege();
        assertEquals(Siege.Admission.RETURNING, game.view().orElseThrow().admission(DEFENDER));
        revive(restored, tag);
        var replay = SiegeData.load(pendingRollback, ZOMBIES);
        replay.reconcileRevival(DEFENDER, tag);
        assertFalse(replay.siege().revive(DEFENDER, new Cell(0, 64, 0), p -> fail(), c -> fail(), p -> fail()));
        var compensated = tag.copy();
        assertTrue(game.advance(game.view().orElseThrow().ticksLeft(), team));
        var repeatedBattle = restored.save(new CompoundTag(), null);
        if (!stalePlayer) {
            var oldPlayer = SiegeData.load(repeatedBattle, ZOMBIES);
            oldPlayer.reconcileRevival(DEFENDER, firstDeath);
            assertTrue(oldPlayer.siege().view().orElseThrow().livingDefender(DEFENDER));
            revive(oldPlayer, firstDeath);
            oldPlayer.reconcileRevival(DEFENDER, firstDeath);
            assertEquals(Siege.Admission.DEFENDER, oldPlayer.siege().view().orElseThrow().admission(DEFENDER));
        }
        restored.reconcileRevival(DEFENDER, tag);
        assertTrue(game.view().orElseThrow().livingDefender(DEFENDER));
        assertTrue(game.defenderDied(defender));
        restored.recordObserver(DEFENDER, tag);
        var playerAhead = SiegeData.load(repeatedBattle, ZOMBIES);
        playerAhead.reconcileRevival(DEFENDER, tag);
        assertEquals(Siege.Admission.OBSERVER, playerAhead.siege().view().orElseThrow().admission(DEFENDER));
        if (stalePlayer) tag = compensated;
        restored = SiegeData.load(restored.save(new CompoundTag(), null), ZOMBIES);
        game = restored.siege();
        restored.reconcileRevival(DEFENDER, tag);
        assertEquals(Siege.Admission.OBSERVER, game.view().orElseThrow().admission(DEFENDER));
        clearWave(game, team);
        var beforeSecondReturn = tag.copy();
        restored.reconcileRevival(DEFENDER, tag);
        assertFalse(game.openVote(team));
        revive(restored, tag);
        assertTrue(game.openVote(team));
        assertTrue(game.vote(1, DEFENDER, WaveRewards.Bonus.HEART, team, n -> fail()));
        assertTrue(game.vote(1, ally.id(), WaveRewards.Bonus.HEART, team, n -> fail()));
        var afterVote = restored.save(new CompoundTag(), null);
        var reloaded = SiegeData.load(afterVote, ZOMBIES);
        reloaded.reconcileRevival(DEFENDER, beforeSecondReturn);
        assertEquals(Siege.Admission.RETURNING, reloaded.siege().view().orElseThrow().admission(DEFENDER));
        revive(reloaded, beforeSecondReturn);
        reloaded = SiegeData.load(afterVote, ZOMBIES);
        reloaded.reconcileRevival(DEFENDER, beforeSecondReturn);
        assertEquals(Siege.Admission.PREPARING, reloaded.siege().view().orElseThrow().admission(DEFENDER));
    }

    @Test
    void playerSavedAfterFallingCannotRejoinAnOlderBattleAsALiveDefender() {
        var data = placed();
        var siege = data.siege();
        var builder = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, n -> {});
        var ally = new Participant(new UUID(4, 4), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var team = List.of(builder, ally);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        var world = data.save(new CompoundTag(), null);
        var playerTag = new CompoundTag();
        assertTrue(siege.defenderDied(builder));
        data.recordObserver(DEFENDER, playerTag);
        var restored = SiegeData.load(world, ZOMBIES);
        assertTrue(restored.siege().pauseIfNeeded(List.of()));
        restored.reconcileRevival(DEFENDER, playerTag);
        var battle = restored.siege().view().orElseThrow();
        assertEquals(Siege.Admission.OBSERVER, battle.admission(DEFENDER));
        assertFalse(restored.siege().resume(DEFENDER, siege.battleId(), team));
        assertTrue(restored.siege().resume(ally.id(), siege.battleId(), team));
    }

    @Test
    void aVictoryMissedByTheObserverSurvivesRestartAndBothSaveOrders() {
        var data = placed();
        var siege = data.siege();
        var notices = new ArrayList<Participant.Notice>();
        var observer = new Participant(DEFENDER, Siege.Dimension.OVERWORLD, true, false, notices::add);
        var ally = new Participant(new UUID(3, 5), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var team = List.of(observer, ally);
        var playerTag = new CompoundTag();
        playerTag.put("Inventory", MiningRecoveryTest.inventory("iron_pickaxe", 1));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.defenderDied(observer));
        data.recordObserver(DEFENDER, playerTag);
        var held = playerTag.getCompound(Player.PERSISTED_NBT_TAG);
        var coal = MiningRecoveryTest.inventory("coal", 4).getCompound(0);
        ObserverItems.hold(held, coal);
        assertFalse(data.canClaimItems(held));
        var olderPlayer = playerTag.copy();
        assertFalse(siege.disconnected(observer, List.of(ally)));
        var pending = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        siege = pending.siege();
        pending.onJoin(observer);
        assertTrue(notices.getLast().view().watchOnly(DEFENDER));
        var enemies = new ArrayList<UUID>();
        assertTrue(siege.deploy(group -> {
            enemies.add(new UUID(7, enemies.size()));
            return enemies.getLast();
        }));
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, List.of(ally)));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(List.of(ally)));
        assertEquals(Siege.Stage.REWARD, siege.view().orElseThrow().stage());
        assertTrue(siege.vote(1, ally.id(), WaveRewards.Bonus.HEART, List.of(ally), n -> fail()));
        var olderWorld = pending.save(new CompoundTag(), null);
        var restored = SiegeData.load(olderWorld, ZOMBIES);
        var world = restored.siege();
        var view = world.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, view.stage());
        assertTrue(view.watchOnly(DEFENDER));
        assertEquals(2, view.rewards().extraHealth());
        var revival = view.revivals().get(DEFENDER);
        assertNotNull(revival);
        assertTrue(world.revive(DEFENDER, new Cell(0, 64, 0), point -> new ReturnPoint.Landing(true, 0, true, false),
                origin -> fail(), p -> true));
        restored.recordRevival(DEFENDER, revival, playerTag);
        assertTrue(restored.canClaimItems(held));
        var inventory = playerTag.getList("Inventory", Tag.TAG_COMPOUND);
        ObserverItems.deliver(held, item -> {
            var inserted = item.copy();
            inserted.putByte("Slot", (byte) 3);
            inventory.add(inserted);
            return null;
        });
        var expected = MiningRecoveryTest.inventory("iron_pickaxe", 1);
        var secondSlot = coal.copy();
        secondSlot.putByte("Slot", (byte) 3);
        expected.add(secondSlot);
        var newerWorld = restored.save(new CompoundTag(), null);
        for (var saved : List.of(olderWorld, newerWorld)) {
            var reloaded = SiegeData.load(saved, ZOMBIES);
            var loaded = playerTag.copy();
            reloaded.reconcileRevival(DEFENDER, loaded);
            reloaded.onJoin(observer);
            assertFalse(notices.getLast().view().watchOnly(DEFENDER));
            assertFalse(reloaded.siege().revive(DEFENDER, new Cell(0, 64, 0), p -> fail(), origin -> fail(), p -> fail()));
            ObserverItems.deliver(loaded.getCompound(Player.PERSISTED_NBT_TAG), item -> fail("duplicate cursor"));
            assertEquals(expected, loaded.get("Inventory"));
        }
        var delayed = SiegeData.load(newerWorld, ZOMBIES);
        delayed.reconcileRevival(DEFENDER, olderPlayer);
        assertTrue(delayed.siege().view().orElseThrow().watchOnly(DEFENDER));
        assertTrue(delayed.siege().revive(DEFENDER, new Cell(0, 64, 0), point -> new ReturnPoint.Landing(true, 0, true, false),
                origin -> fail(), p -> true));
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
        var reloaded = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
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
        var returned = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        returned.onJoin(player);
        assertTrue(notices.getFirst().paused());
        assertEquals(before, notices.getFirst().view());
        var again = SiegeData.load(returned.save(new CompoundTag(), null), ZOMBIES);
        notices.clear();
        again.onJoin(player);
        assertTrue(notices.getFirst().paused());
        assertTrue(again.siege().resume(DEFENDER, offline.battleId(), List.of(player)));
        assertEquals(before, notices.getLast().view());
        assertFalse(notices.getLast().paused());
        assertFalse(SiegeData.load(again.save(new CompoundTag(), null), ZOMBIES).siege().paused());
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
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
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
