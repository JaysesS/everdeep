package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static org.junit.jupiter.api.Assertions.*;

class ExpeditionTest {
    private final Cell firstGate = new Cell(-30, 70, 100);
    private final Cell secondGate = new Cell(80, 67, 5);
    private final Cell exit = new Cell(0, 79, 0);
    private final Cell ore = new Cell(20, 17, -7);
    private final Map<Cell, String> mine = new HashMap<>(Map.of(ore, "iron"));
    private final Siege siege = new Siege(ZOMBIES);
    private int platforms;

    private final class Miner implements Expeditions.Travel {
        final UUID id;
        ReturnPoint spawn;
        ReturnPoint position;
        final Map<String, String> carried = new HashMap<>(Map.of("head", "helmet", "bag", "coal"));
        Set<Cell> blocked = Set.of();
        boolean loaded = true;
        boolean cancelled;
        ReturnPoint backup;
        boolean buried;
        Runnable duringInspection = () -> {};
        final List<Participant.Notice> notices = new ArrayList<>();

        Miner(int number, Cell entry) {
            id = new UUID(1, number);
            spawn = new ReturnPoint(OVERWORLD, entry);
            position = new ReturnPoint(OVERWORLD, entry);
        }

        @Override public MiningPortals.Site portals() { return MiningPortalsTest.READY; }
        @Override public Cell preparePlatform() {
            platforms++;
            mine.put(exit, "return_gate");
            return exit;
        }

        @Override public ReturnPoint.Surface surfaceExit(Cell entrance) {
            return new ReturnPoint.Surface(backup, !loaded);
        }

        @Override public ReturnPoint.Landing inspect(ReturnPoint point) {
            duringInspection.run();
            return new ReturnPoint.Landing(true, 0, loaded, (buried && !point.equals(backup))
                    || blocked.contains(point.feet()) || point.feet().equals(exit));
        }

        @Override public boolean move(ReturnPoint target) {
            if (cancelled) return false;
            position = target;
            return true;
        }

        Expeditions.Result activate(Cell gate) {
            return siege.useGate(id, position.dimension(), gate, this);
        }

        Participant online() {
            return Participant.online(id, position.dimension(), true, false, false, () -> {
                if (siege.mustLeaveMine(position.dimension(), true)) returnToEntry();
            }, notices::add);
        }

        boolean returnToEntry() {
            return siege.leaveMine(id, new Cell(0, 64, 0), this::inspect, this::surfaceExit, this::move);
        }

        void setSpawnHere() {
            if (Siege.canSetSpawn(position.dimension())) spawn = position;
        }

        String block(Cell pos) {
            assertEquals(MINING, position.dimension());
            return mine.get(pos);
        }
    }

    @Test
    void twoGatesReachOneMineAndReturnTheSamePlayersToTheirOwnEntrances() {
        var first = new Miner(1, firstGate);
        var second = new Miner(2, secondGate);
        first.spawn = null;
        second.spawn = null;
        first.setSpawnHere();
        second.setSpawnHere();
        assertEquals(first.position, first.spawn);
        assertEquals(second.position, second.spawn);
        visitTogether(first, second, ore);
        assertTrue(siege.view().isEmpty());
        var target = new Siege.Target(new Cell(0, 70, 0), new Cell(0, 69, 0));
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        var team = List.of(new Participant(first.id, OVERWORLD, true, false, n -> {}),
                new Participant(second.id, OVERWORLD, true, false, n -> {}));
        siege.placeCore(target, OVERWORLD, true, target, site, team);
        var otherOre = new Cell(20, 16, -7);
        mine.put(otherOre, "iron");
        first.carried.remove("hand");
        visitTogether(first, second, otherOre);
        assertFalse(mine.containsKey(ore));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
    }

    private void visitTogether(Miner first, Miner second, Cell deposit) {
        assertEquals(Expeditions.Result.ENTERED, first.activate(firstGate));
        second.blocked = Set.of(first.position.feet());
        assertEquals(Expeditions.Result.ENTERED, second.activate(secondGate));
        assertEquals(1, platforms);
        assertNotEquals(first.position, second.position);
        assertEquals("return_gate", first.block(exit));
        assertEquals("return_gate", second.block(exit));
        first.setSpawnHere();
        second.setSpawnHere();
        assertEquals("iron", first.block(deposit));
        first.carried.put("hand", mine.remove(deposit));
        assertNull(second.block(deposit));
        assertEquals(Expeditions.Result.RETURNED, second.activate(exit));
        assertEquals(new ReturnPoint(OVERWORLD, secondGate), second.position);
        assertEquals(MINING, first.position.dimension());
        assertEquals(Expeditions.Result.RETURNED, first.activate(exit));
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), first.position);
        assertEquals(Map.of("head", "helmet", "bag", "coal", "hand", "iron"), first.carried);
        assertEquals(Map.of("head", "helmet", "bag", "coal"), second.carried);
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), first.spawn);
        assertEquals(new ReturnPoint(OVERWORLD, secondGate), second.spawn);
    }

    @Test
    void loadingDoesNotCreateMultiplePlatformsOrLoseTheReturnWhenTeleportIsCancelled() {
        var miner = new Miner(1, firstGate);
        miner.loaded = false;
        assertEquals(Expeditions.Result.LOADING, miner.activate(firstGate));
        assertTrue(siege.expeditions().entrances().isEmpty());
        assertEquals(OVERWORLD, miner.position.dimension());
        miner.loaded = true;
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.cancelled = true;
        assertEquals(Expeditions.Result.BLOCKED, miner.activate(exit));
        assertEquals(MINING, miner.position.dimension());
        miner.cancelled = false;
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(1, platforms);
        assertTrue(siege.expeditions().entrances().isEmpty());
    }

    @Test
    void aChangeOfGenerationDuringInspectionCancelsTheRequest() {
        var miner = new Miner(1, firstGate);
        miner.duringInspection = () -> siege.restoreExpeditions(new Expeditions(null, Map.of()));
        assertEquals(Expeditions.Result.CLOSED, miner.activate(firstGate));
        assertEquals(OVERWORLD, miner.position.dimension());
        assertTrue(siege.expeditions().entrances().isEmpty());
    }

    @Test
    void whenTheEntireEntranceIsBuriedTheSurfaceFallbackIsCheckedBeforeReturn() {
        var miner = new Miner(1, firstGate);
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.buried = true;
        miner.loaded = false;
        assertEquals(Expeditions.Result.LOADING, miner.activate(exit));
        assertEquals(MINING, miner.position.dimension());
        assertEquals(firstGate, siege.expeditions().entrances().get(miner.id));
        miner.loaded = true;
        assertEquals(Expeditions.Result.BLOCKED, miner.activate(exit));
        miner.backup = new ReturnPoint(OVERWORLD, new Cell(-30, 110, 100));
        miner.blocked = Set.of(miner.backup.feet());
        assertEquals(Expeditions.Result.BLOCKED, miner.activate(exit));
        assertEquals(MINING, miner.position.dimension());
        miner.blocked = Set.of();
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(miner.backup, miner.position);
    }

    private void startPreparation(List<Participant> team) {
        var target = new Siege.Target(new Cell(0, 70, 0), new Cell(0, 69, 0));
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell part) { return true; }
            @Override public boolean install(List<Cell> parts) { return true; }
        };
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, OVERWORLD, true, target, site, team));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void startReturnsBothMinersWithTheirLootWithoutExtendingPreparation(boolean ready) {
        var first = new Miner(1, firstGate);
        var second = new Miner(2, secondGate);
        startPreparation(List.of(first.online(), second.online()));
        assertEquals(Expeditions.Result.ENTERED, first.activate(firstGate));
        assertEquals(Expeditions.Result.ENTERED, second.activate(secondGate));
        first.carried.put("hand", mine.remove(ore));
        second.blocked = Set.of(secondGate);
        var miners = List.of(first.online(), second.online());
        var preparation = siege.view().orElseThrow();
        if (ready) {
            assertTrue(siege.ready(first.id, siege.battleId(), true, miners));
            assertEquals(MINING, first.position.dimension());
            assertTrue(siege.ready(second.id, siege.battleId(), true, miners));
        } else {
            assertTrue(siege.advance(preparation.ticksLeft(), miners));
        }
        var battle = first.notices.getLast().view();
        assertEquals(Siege.Stage.BATTLE, battle.stage());
        assertEquals(0, battle.ticksLeft());
        assertEquals(preparation.wave(), battle.wave());
        assertEquals(battle, second.notices.getLast().view());
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), first.position);
        assertEquals(OVERWORLD, second.position.dimension());
        var feet = second.position.feet();
        assertEquals(1, Math.abs(feet.x() - secondGate.x()) + Math.abs(feet.y() - secondGate.y())
                + Math.abs(feet.z() - secondGate.z()));
        assertEquals(Map.of("head", "helmet", "bag", "coal", "hand", "iron"), first.carried);
        assertEquals(Map.of("head", "helmet", "bag", "coal"), second.carried);
        assertTrue(siege.expeditions().entrances().isEmpty());
        assertEquals(Expeditions.Result.CLOSED, first.activate(firstGate));
    }

    @Test
    void loadingTheExitStopsMiningButNotTheBattleAndResumeRetriesTheTransfer() {
        var miner = new Miner(1, firstGate);
        startPreparation(List.of(miner.online()));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.loaded = false;
        var online = List.of(miner.online());
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), online));
        var battle = miner.notices.getLast().view();
        assertEquals(Siege.Stage.BATTLE, battle.stage());
        assertTrue(siege.mustLeaveMine(miner.position.dimension(), true));
        assertFalse(siege.mustLeaveMine(MINING, false));
        assertFalse(siege.mustLeaveMine(OVERWORLD, true));
        assertEquals(firstGate, siege.expeditions().entrances().get(miner.id));
        assertEquals(Expeditions.Result.CLOSED, miner.activate(exit));
        assertTrue(siege.disconnected(miner.online(), List.of()));
        miner.loaded = true;
        siege.onJoin(miner.online());
        assertTrue(miner.notices.getLast().paused());
        assertEquals(MINING, miner.position.dimension());
        assertTrue(siege.resume(miner.id, siege.battleId(), online));
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), miner.position);
        assertEquals(battle, miner.notices.getLast().view());
        assertFalse(siege.mustLeaveMine(miner.position.dimension(), true));
    }

    @Test
    void changingTheRosterDuringReturnDoesNotSkipAnotherMinersStart() {
        var first = new Miner(1, firstGate);
        var second = new Miner(2, secondGate);
        startPreparation(List.of(first.online(), second.online()));
        assertEquals(Expeditions.Result.ENTERED, first.activate(firstGate));
        assertEquals(Expeditions.Result.ENTERED, second.activate(secondGate));
        first.duringInspection = () -> siege.defenderDied(first.id);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(first.online(), second.online())));
        assertTrue(siege.view().orElseThrow().fallen().contains(first.id));
        assertEquals(MINING, first.position.dimension());
        assertEquals(firstGate, siege.expeditions().entrances().get(first.id));
        assertFalse(first.returnToEntry());
        assertEquals(Siege.Stage.BATTLE, second.notices.getLast().view().stage());
        assertEquals(new ReturnPoint(OVERWORLD, secondGate), second.position);
    }

    @Test
    void aPauseDuringCountdownDeliveryStaysVisibleToTheRemainingGuest() {
        var miner = new Miner(1, firstGate);
        var ally = new Miner(2, secondGate);
        var guest = new Participant(ally.id, OVERWORLD, true, true, ally.notices::add);
        startPreparation(List.of(miner.online(), guest));
        var leaving = new Participant(miner.id, MINING, true, false,
                n -> siege.disconnected(miner.online(), List.of(guest)));
        assertFalse(siege.advance(20, List.of(leaving, guest)));
        assertTrue(siege.paused());
        assertTrue(ally.notices.getLast().paused());
    }

    @Test
    void aPauseDuringReturnCannotBeOverwrittenByTheStartAnnouncement() {
        var miner = new Miner(1, firstGate);
        var ally = new Miner(2, secondGate);
        var guest = new Participant(ally.id, OVERWORLD, true, true, ally.notices::add);
        startPreparation(List.of(miner.online(), guest));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        var team = List.of(miner.online(), guest);
        miner.duringInspection = () -> siege.disconnected(team.getFirst(), List.of(guest));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.paused());
        assertTrue(ally.notices.getLast().paused());
        assertEquals(MINING, miner.position.dimension());
    }

    @Test
    void returnInterruptedByPauseKeepsTheEntryAndRepeatsOnlyOnResume() {
        var miner = new Miner(1, firstGate);
        startPreparation(List.of(miner.online()));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        var team = List.of(miner.online());
        miner.duringInspection = () -> siege.pauseIfNeeded(List.of());
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertTrue(siege.paused());
        assertEquals(MINING, miner.position.dimension());
        assertEquals(firstGate, siege.expeditions().entrances().get(miner.id));
        miner.duringInspection = () -> {};
        assertTrue(siege.resume(miner.id, siege.battleId(), team));
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), miner.position);
        assertTrue(siege.expeditions().entrances().isEmpty());
    }

    @Test
    void lateEntryDoesNotSendTheMinerBackDownOnceTheFightHasStarted() {
        var miner = new Miner(1, firstGate);
        var team = List.of(miner.online());
        startPreparation(team);
        miner.duringInspection = () -> siege.advance(siege.view().orElseThrow().ticksLeft(), team);
        assertEquals(Expeditions.Result.CLOSED, miner.activate(firstGate));
        assertEquals(Siege.Stage.BATTLE, siege.view().orElseThrow().stage());
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), miner.position);
        assertTrue(siege.expeditions().entrances().isEmpty());
    }

    @Test
    void victoryWhileCheckingTheLandingCancelsTheBattleTransfer() {
        var miner = new Miner(1, firstGate);
        startPreparation(List.of(miner.online()));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.loaded = false;
        var team = List.of(miner.online());
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        var enemies = new ArrayList<UUID>();
        siege.deploy(group -> {
            enemies.add(new UUID(2, enemies.size()));
            return enemies.getLast();
        });
        for (var enemy : enemies) assertTrue(siege.enemyDied(enemy, team));
        miner.loaded = true;
        miner.duringInspection = () -> {
            miner.duringInspection = () -> {};
            assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        };
        assertFalse(miner.returnToEntry());
        assertEquals(MINING, miner.position.dimension());
        assertEquals(firstGate, siege.expeditions().entrances().get(miner.id));
        assertTrue(siege.mustLeaveMine(miner.position.dimension(), true));
        assertTrue(miner.returnToEntry());
        assertEquals(new ReturnPoint(OVERWORLD, firstGate), miner.position);
        assertEquals(Expeditions.Result.CLOSED, miner.activate(firstGate));
    }

    @Test
    void transferRechecksTheGenerationAfterInspectingTheDestination() {
        var miner = new Miner(1, firstGate);
        startPreparation(List.of(miner.online()));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        var original = miner.position;
        var next = new Expeditions(1, 1, exit, Map.of(miner.id, secondGate));
        miner.duringInspection = () -> siege.restoreExpeditions(next);
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(miner.online())));
        assertEquals(original, miner.position);
        assertEquals(secondGate, siege.expeditions().entrances().get(miner.id));
    }

    @Test
    void duringPreparationReturnUsesTheNearestSafeSpaceAndCannotReopenDuringBattle() {
        var miner = new Miner(1, firstGate);
        var defender = new Participant(miner.id, OVERWORLD, true, false, notice -> {});
        startPreparation(List.of(defender));
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        miner.blocked = Set.of(firstGate);
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(OVERWORLD, miner.position.dimension());
        assertNotEquals(firstGate, miner.position.feet());
        siege.advance(siege.view().orElseThrow().ticksLeft(), List.of(defender));
        assertEquals(Expeditions.Result.CLOSED, miner.activate(firstGate));
        assertEquals(1, platforms);
    }

    @Test
    void scenario47ASecondTripWithAPartiallyUsedPackDoesNotRefreshItsCharge() {
        var miner = new Miner(47, firstGate);
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        var pack = new Jetpack(GearRarity.COMMON, 72);
        for (int tick = 0; tick < 5; tick++) {
            pack = siege.thrust(miner.online(), pack, true, true).orElseThrow().pack();
        }
        assertEquals(3, pack.remaining());
        var carried = pack;
        miner.duringInspection = () -> assertTrue(siege.recharge(miner.online(), carried, true, true).isEmpty());
        assertEquals(Expeditions.Result.RETURNED, miner.activate(exit));
        assertEquals(OVERWORLD, miner.position.dimension());
        assertTrue(siege.recharge(miner.online(), null, true, false).isEmpty());
        assertEquals(Expeditions.Result.ENTERED, miner.activate(firstGate));
        assertEquals(MINING, miner.position.dimension());
        assertTrue(siege.recharge(miner.online(), carried, false, false).isEmpty());
        var resumed = siege.thrust(miner.online(), carried, true, true).orElseThrow();
        assertEquals(2, resumed.pack().remaining());
    }
}
