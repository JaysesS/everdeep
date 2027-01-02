package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static org.junit.jupiter.api.Assertions.*;

class MiningRecoveryTest {
    private final UUID one = new UUID(1, 7);
    private final UUID two = new UUID(2, 7);
    private final Cell entrance = new Cell(15, 70, -90);
    private final Cell gate = new Cell(0, 85, 0);
    private final MiningPortals.Platform platform = readyPlatform(gate);

    static MiningPortals.Platform readyPlatform(Cell gate) {
        return new MiningPortals.Platform(gate, new MiningPortals.Site() {
            public boolean inside(Cell pos) { return true; }
            public boolean matches(Cell pos, MiningPortals.Part part) { return true; }
            public boolean place(Cell pos, MiningPortals.Part part) { return fail(); }
        });
    }

    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> online = List.of(
            new Participant(one, Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(two, Siege.Dimension.OVERWORLD, true, false, right::add));

    static ListTag inventory(String item, int count) {
        var stack = new CompoundTag();
        stack.putByte("Slot", (byte) 2);
        stack.putString("id", "minecraft:" + item);
        stack.putInt("count", count);
        var items = new ListTag();
        items.add(stack);
        return items;
    }

    private SiegeData battle(List<Participant> team) {
        var data = new SiegeData(ZOMBIES);
        var siege = data.siege();
        var target = new Siege.Target(new Cell(15, 63, 42), new Cell(15, 62, 42));
        siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, team);
        siege.restoreExpeditions(new Expeditions(gate, Map.of(one, entrance)));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        return data;
    }

    private SiegeData outcome(boolean defeat) {
        var data = battle(online);
        var siege = data.siege();
        if (defeat) {
            siege.defenderDied(one);
            siege.defenderDied(two);
            assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(online));
        } else {
            var enemies = new ArrayList<UUID>();
            siege.deploy(group -> {
                enemies.add(new UUID(3, enemies.size()));
                return enemies.getLast();
            });
            for (var id : enemies) siege.enemyDied(id, online);
            assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        }
        return data;
    }

    private SiegeData restart(SiegeData data) {
        return SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
    }

    @Test
    void resumeImmediatelyReturnsAMinerRedirectedToOverworldSpawnDuringThePause() {
        var miner = new Participant(one, Siege.Dimension.MINING, true, false, left::add);
        var data = battle(List.of(miner));
        assertTrue(data.siege().disconnected(miner, List.of()));
        var restored = restart(data);
        var saved = new CompoundTag();
        MiningWorlds.entered(saved, 0, entrance);
        var tag = new CompoundTag();
        tag.putString("Dimension", "everdeep:mining");
        tag.put("Inventory", inventory("iron_pickaxe", 1));
        var redirected = MiningWorlds.login(tag, restored, one, saved);
        assertEquals("minecraft:overworld", redirected.getString("Dimension"));
        assertTrue(MiningWorlds.awaitingReturn(saved));
        var landings = new ArrayList<ReturnPoint>();
        var returned = Participant.online(one, Siege.Dimension.OVERWORLD, true, false, false,
                () -> restored.siege().leaveMine(one, gate,
                        point -> new ReturnPoint.Landing(true, 0, true, false), pos -> fail(), landings::add), left::add);
        restored.onJoin(returned);
        assertTrue(left.getLast().paused());
        assertTrue(landings.isEmpty());
        assertTrue(restored.siege().resume(one, data.siege().battleId(), List.of(returned)));
        assertEquals(List.of(new ReturnPoint(Siege.Dimension.OVERWORLD, entrance)), landings);
        assertEquals(inventory("iron_pickaxe", 1), redirected.get("Inventory"));
        assertTrue(restored.siege().expeditions().entrances().isEmpty());
    }

    @Test
    void interruptedVictoryReopensTheSameFolderOnlyAfterThePlatformIsReady() {
        var data = restart(outcome(false));
        var siege = data.siege();
        assertEquals(1L, MiningWorlds.folderOnLoad(siege));
        assertFalse(siege.canStayInMine(1));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(online));
        assertTrue(siege.leaveMine(one, gate, p -> new ReturnPoint.Landing(true, 0, true, false),
                pos -> fail(), point -> point.feet().equals(entrance)));
        data = restart(data);
        assertFalse(data.siege().expeditions().entrances().containsKey(one));
        data.siege().advanceVote(1200, online, n -> 0);
        var settled = data.siege().view().orElseThrow();
        assertEquals(2, settled.wave().number());
        assertNotEquals(WaveRewards.NONE, settled.rewards());
        assertFalse(data.siege().renewMine(Set.of(), List.of(), n -> null));
        data = restart(data);
        assertEquals(1L, MiningWorlds.folderOnLoad(data.siege()));
        assertFalse(data.siege().canStayInMine(1));
        assertTrue(data.siege().renewMine(Set.of(), List.of(), n -> {
            assertEquals(1L, n);
            return platform;
        }));
        data = restart(data);
        assertFalse(data.siege().renewMine(Set.of(), List.of(), n -> fail()));
        assertEquals(Siege.Outcome.UNDECIDED, data.siege().finishBattle(online));
        assertEquals(settled, data.siege().view().orElseThrow());
        assertEquals(1, data.siege().history().bestClearedWave());
        assertEquals(gate, data.siege().expeditions().exit());
        assertTrue(data.siege().canStayInMine(1));
        left.clear();
        right.clear();
        for (var member : online) data.onJoin(member);
        assertEquals(settled, left.getLast().view());
        assertEquals(left.getLast(), right.getLast());
    }

    @Test
    void aPlayerSaveBehindTheWorldRetainsTheOriginalEntryWithoutRestoringAnyInventorySnapshot() {
        var data = outcome(false);
        var saved = new CompoundTag();
        MiningWorlds.entered(saved, 0, entrance);
        assertTrue(data.siege().leaveMine(one, gate, p -> new ReturnPoint.Landing(true, 0, true, false),
                pos -> fail(), point -> true));
        assertTrue(data.siege().renewMine(Set.of(), List.of(), n -> platform));
        var restored = restart(data);
        var tag = new CompoundTag();
        tag.putString("Dimension", "everdeep:mining");
        tag.put("Inventory", inventory("iron_ingot", 32));
        var returned = MiningWorlds.login(tag, restored, one, saved);
        assertEquals("minecraft:overworld", returned.getString("Dimension"));
        var siege = restored.siege();
        var actual = new ArrayList<ReturnPoint>();
        assertTrue(siege.leaveMine(one, MiningWorlds.returnOrigin(saved, gate),
                p -> new ReturnPoint.Landing(true, 0, true, false), pos -> fail(), actual::add));
        assertEquals(List.of(new ReturnPoint(Siege.Dimension.OVERWORLD, entrance)), actual);
        assertEquals(inventory("iron_ingot", 32), returned.get("Inventory"));
    }

    @Test
    void defeatDoesNotRepeatASavedReturnAndReplaysOnlyTheMissingReturnForTheOtherPlayer() {
        var pending = restart(outcome(true));
        var defeat = left.getLast();
        assertEquals(Siege.Stage.DEFEAT, defeat.view().stage());
        left.clear();
        right.clear();
        var earlierWorld = restart(pending);
        var first = new CompoundTag();
        var second = new CompoundTag();
        var oldSecond = second.copy();
        for (var player : online) {
            assertTrue(pending.siege().returnAfterDefeat(player.id(), null, entrance,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), point -> true));
            pending.recordReturn(player.id(), player.id().equals(one) ? first : second);
        }
        var firstTag = new CompoundTag();
        firstTag.putString("Dimension", "minecraft:overworld");
        firstTag.put("Inventory", inventory("iron_axe", 1));
        var secondTag = new CompoundTag();
        secondTag.putString("Dimension", "everdeep:mining");
        secondTag.put("Inventory", inventory("iron_pickaxe", 1));
        assertSame(firstTag, MiningWorlds.login(firstTag, earlierWorld, one, first));
        assertEquals(Set.of(two), earlierWorld.siege().pendingReturns());
        assertTrue(pending.siege().renewMine(Set.of(), List.of(), n -> platform));
        var laterWorld = restart(pending);
        assertEquals(inventory("iron_axe", 1), MiningWorlds.login(firstTag, laterWorld, one, first).get("Inventory"));
        var redirected = MiningWorlds.login(secondTag, laterWorld, two, oldSecond);
        assertEquals(inventory("iron_pickaxe", 1), redirected.get("Inventory"));
        assertEquals("minecraft:overworld", redirected.getString("Dimension"));
        assertEquals(Set.of(two), laterWorld.siege().pendingReturns());
        assertEquals(Siege.Outcome.UNDECIDED, laterWorld.siege().finishBattle(online));
        assertEquals(1, laterWorld.siege().history().defeats());
        assertEquals(1, laterWorld.siege().expeditions().generation());
        assertTrue(laterWorld.siege().returnAfterDefeat(two, null, gate,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), point -> true));
        laterWorld.recordReturn(two, oldSecond);
        var last = restart(laterWorld);
        assertSame(redirected, MiningWorlds.login(redirected, last, two, oldSecond));
        assertTrue(last.siege().pendingReturns().isEmpty());
        for (var member : online) last.onJoin(member, online);
        assertTrue(defeat.announcement());
        assertEquals(List.of(new Participant.Notice(defeat.view(), Participant.Event.DEFEAT_RECAP)), left);
        assertTrue(left.getFirst().announcement());
        assertEquals(left, right);
        assertTrue(last.siege().view().isEmpty());
        assertEquals(1, last.siege().history().defeats());
    }

    @Test
    void replayingAnOldOutcomeCannotSettleTheNextBattleEvenWhenItIsReadyToEnd() {
        var data = restart(outcome(false));
        var siege = data.siege();
        siege.advanceVote(1200, online, n -> 0);
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> platform));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
        siege.defenderDied(one);
        siege.defenderDied(two);
        var later = restart(data).siege();
        var current = later.view().orElseThrow();
        assertEquals(Siege.Outcome.UNDECIDED, later.finishBattle(1, online, p -> fail(), p -> fail()));
        assertEquals(current, later.view().orElseThrow());
        assertEquals(1, later.expeditions().generation());
        assertEquals(Siege.Outcome.DEFEAT, later.finishBattle(2, online, p -> {}, p -> {}));
        assertEquals(2, later.expeditions().next());
    }

    @Test
    void aPlayerAheadOfTheLatestWorldSaveStillHasAWorkingReturnGate() {
        var data = new SiegeData(ZOMBIES);
        data.siege().restoreExpeditions(new Expeditions(2, 2, gate, Map.of()));
        var newerPlayer = new CompoundTag();
        newerPlayer.putString("Dimension", "everdeep:mining");
        newerPlayer.put("Inventory", inventory("compass", 1));
        var persisted = new CompoundTag();
        MiningWorlds.entered(persisted, 2, entrance);
        var login = MiningWorlds.login(newerPlayer, data, one, persisted);
        assertEquals("everdeep:mining", login.getString("Dimension"));
        assertEquals(entrance, restart(data).siege().expeditions().entrances().get(one));
        assertEquals(inventory("compass", 1), login.get("Inventory"));

        var olderWorld = new SiegeData(ZOMBIES);
        olderWorld.siege().restoreExpeditions(new Expeditions(1, 2, gate, Map.of()));
        var redirected = MiningWorlds.login(newerPlayer, olderWorld, one, persisted);
        assertEquals("minecraft:overworld", redirected.getString("Dimension"));
        assertEquals(inventory("compass", 1), redirected.get("Inventory"));
        assertFalse(olderWorld.siege().canStayInMine(2));
    }

    @Test
    void partialPortalChunksCannotChangeThePlannedHeightOrOpenAnotherGeneration() {
        var data = outcome(false);
        var committed = new ArrayList<CompoundTag>();
        var target = data.siege().expeditions().planPlatform(() -> gate,
                () -> committed.add(data.save(new CompoundTag(), null)));
        assertEquals(gate, target);
        var restored = SiegeData.load(committed.getFirst(), ZOMBIES);
        var siege = restored.siege();
        assertFalse(siege.canStayInMine(1));
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> {
            var planned = siege.expeditions().planPlatform(() -> new Cell(0, 90, 0),
                    () -> fail("the same platform is already committed"));
            return new MiningPortals.Platform(planned, platform.site());
        }));
        var last = restart(restored).siege();
        assertEquals(gate, last.expeditions().exit());
        assertEquals(1, last.expeditions().generation());
    }

    @Test
    void missingASecondDefeatDoesNotRepeatAReturnAlreadySavedByThePlayer() {
        var data = outcome(true);
        var worldBehind = restart(data);
        var first = new CompoundTag();
        assertTrue(data.siege().returnAfterDefeat(one, null, entrance,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), point -> true));
        data.recordReturn(one, first);
        var siege = worldBehind.siege();
        assertTrue(siege.renewMine(Set.of(), List.of(), n -> platform));
        assertTrue(siege.returnAfterDefeat(two, null, entrance,
                p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), point -> true));
        var second = new CompoundTag();
        worldBehind.recordReturn(two, second);
        var solo = List.of(online.getLast());
        var target = new Siege.Target(new Cell(30, 65, 40), new Cell(30, 64, 40));
        finishRewards(siege, solo);
        siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, new Siege.Site() {
            public boolean freeAndSupported(Cell pos) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, solo);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), solo));
        siege.defenderDied(two);
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(solo));
        var loaded = restart(worldBehind);
        var tag = new CompoundTag();
        tag.putString("Dimension", "minecraft:overworld");
        MiningWorlds.login(tag, loaded, one, first);
        MiningWorlds.login(tag, loaded, two, second);
        assertEquals(2, loaded.siege().history().defeats());
        assertEquals(Set.of(two), loaded.siege().pendingReturns());
        assertFalse(loaded.siege().returnAfterDefeat(one, null, entrance,
                p -> fail(), () -> fail(), point -> fail()));
    }

    @Test
    void theSavedPersonalEntranceWinsOverTheOldWorldCopyAfterMissingASwap() {
        var newer = new Cell(880, 74, 180);
        var player = new CompoundTag();
        MiningWorlds.entered(player, 0, newer);
        var tag = new CompoundTag();
        tag.putString("Dimension", "everdeep:mining");
        var data = restart(outcome(false));
        assertTrue(data.siege().renewMine(Set.of(), List.of(), n -> platform));
        var login = MiningWorlds.login(tag, data, one, player);
        assertEquals("minecraft:overworld", login.getString("Dimension"));
        var moves = new ArrayList<ReturnPoint>();
        assertTrue(data.siege().leaveMine(one, MiningWorlds.returnOrigin(player, gate),
                p -> new ReturnPoint.Landing(true, 0, true, false), pos -> fail(), moves::add));
        assertEquals(List.of(new ReturnPoint(Siege.Dimension.OVERWORLD, newer)), moves);
    }
}
