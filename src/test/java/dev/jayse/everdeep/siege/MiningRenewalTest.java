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
import static org.junit.jupiter.api.Assertions.*;

class MiningRenewalTest {
    private final UUID one = new UUID(1, 1);
    private final UUID two = new UUID(2, 2);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> players = List.of(
            new Participant(one, Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(two, Siege.Dimension.OVERWORLD, true, false, right::add));
    private final Cell entrance = new Cell(125, 70, -40);
    private final Cell exit = new Cell(0, 90, 0);
    private final Cell core = new Cell(0, 68, -40);
    private final Cell tunnel = new Cell(10, 14, 2);
    private final Wave wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final List<Long> opened = new ArrayList<>();
    private final Cell wall = new Cell(5, 68, -40);
    private final Map<Cell, String> world = new HashMap<>(Map.of(entrance, "house", core, "core", wall, "wall"));
    private Map<Cell, String> mining = new HashMap<>(Map.of(tunnel, "air", exit, "chest"));
    private final List<String> ground = new ArrayList<>(List.of("ore"));

    private final Construction buildings = new Construction(Map.of(entrance, "house", wall, "wall"));

    private Siege.Outcome finish() {
        return siege.finishBattle(players, world::remove,
                center -> buildings.losses(center, world::get).forEach(world::remove));
    }

    private void win() {
        siege.restoreExpeditions(new Expeditions(exit, Map.of(one, entrance, two, core)));
        siege.advance(wave.preparationTicks(), players);
        var enemy = new UUID(3, 3);
        siege.deploy(group -> enemy);
        siege.enemyDied(enemy, players);
        assertEquals(Siege.Outcome.VICTORY, finish());
        assertEquals(Siege.Outcome.UNDECIDED, finish());
    }

    private MiningPortals.Platform create(long generation) {
        opened.add(generation);
        mining = new HashMap<>(Map.of(tunnel, "stone", exit, "gate"));
        ground.clear();
        return new MiningPortals.Platform(exit, MiningPortalsTest.READY);
    }

    private void checkBothEntrances(long expectedGeneration) {
        var seen = new HashMap<UUID, Long>();
        for (var player : players) {
            var id = player.id();
            var gate = id.equals(one) ? entrance : core;
            var result = siege.useGate(id, Siege.Dimension.OVERWORLD, gate, new Expeditions.Travel() {
                public MiningPortals.Site portals() { return MiningPortalsTest.READY; }
                public Cell preparePlatform() { return fail("platform already exists"); }
                public ReturnPoint.Surface surfaceExit(Cell entrance) { return fail(); }
                public ReturnPoint.Landing inspect(ReturnPoint point) {
                    return new ReturnPoint.Landing(true, 0, true, point.feet().equals(exit));
                }
                public boolean move(ReturnPoint target) {
                    assertEquals(Siege.Dimension.MINING, target.dimension());
                    assertEquals("stone", mining.get(tunnel));
                    assertEquals("gate", mining.get(exit));
                    seen.put(id, siege.expeditions().generation());
                    return true;
                }
            });
            assertEquals(Expeditions.Result.ENTERED, result);
        }
        assertEquals(Map.of(one, expectedGeneration, two, expectedGeneration), seen);
    }

    @Test
    void victoryThenDefeatEachReplaceOnlyTheMineOnceForBothPlayers() {
        win();
        assertTrue(siege.expeditions().changing());
        assertFalse(siege.renewMine(Set.of(one), List.of(), this::create));
        assertTrue(opened.isEmpty());
        assertTrue(siege.renewMine(Set.of(), List.of(), this::create));
        assertFalse(siege.renewMine(Set.of(), List.of(), this::create));
        assertEquals(List.of(1L), opened);
        assertEquals(Map.of(tunnel, "stone", exit, "gate"), mining);
        assertTrue(ground.isEmpty());
        assertFalse(siege.canStayInMine(1L));
        siege.advanceVote(1200, players, n -> 0);
        assertTrue(siege.canStayInMine(1L));
        assertEquals(Map.of(entrance, "house", core, "core", wall, "wall"), world);
        checkBothEntrances(1);
        mining.put(tunnel, "air");
        ground.add("coal");
        siege.advance(siege.view().orElseThrow().ticksLeft(), players);
        siege.defenderDied(one);
        siege.defenderDied(two);
        assertEquals(Siege.Outcome.DEFEAT, finish());
        assertEquals(Siege.Outcome.UNDECIDED, finish());
        assertTrue(siege.renewMine(Set.of(), List.of(), this::create));
        assertFalse(siege.renewMine(Set.of(), List.of(), this::create));
        assertEquals(List.of(1L, 2L), opened);
        assertEquals(Map.of(tunnel, "stone", exit, "gate"), mining);
        assertTrue(ground.isEmpty());
        assertEquals(Map.of(entrance, "house"), world);
        assertEquals(1, siege.history().bestClearedWave());
        assertTrue(siege.canStayInMine(2L));
        assertFalse(siege.canStayInMine(0L));
        assertEquals(entrance, siege.expeditions().entrances().get(one));
        assertEquals(core, siege.expeditions().entrances().get(two));
        for (var player : players) {
            assertEquals(Expeditions.Result.CLOSED, siege.useGate(player.id(), Siege.Dimension.OVERWORLD,
                    entrance, org.mockito.Mockito.mock(Expeditions.Travel.class)));
            assertTrue(siege.returnAfterDefeat(player.id(), null, entrance,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> null, p -> true));
        }
        checkBothEntrances(2);
    }

    @Test
    void failedPreparationRetriesTheSameGenerationWithoutAdmittingStaleRequests() {
        win();
        var attempts = new ArrayList<Long>();
        assertFalse(siege.renewMine(Set.of(), List.of(), number -> {
            attempts.add(number);
            return null;
        }));
        assertTrue(siege.expeditions().changing());
        assertFalse(siege.canStayInMine(0));
        assertTrue(siege.renewMine(Set.of(), List.of(), this::create));
        assertEquals(attempts, opened);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void disconnectWhileResumingCannotReleaseTheNewPause(boolean preparation) {
        win();
        if (preparation) siege.advanceVote(1200, players, n -> 0);
        assertTrue(siege.pauseIfNeeded(List.of()));
        var guest = new Participant(new UUID(2, 3), Siege.Dimension.OVERWORLD, true, true, right::add);
        var returned = Participant.online(one, Siege.Dimension.OVERWORLD, true, false, false,
                () -> siege.leaveMine(one, core, p -> {
                    siege.disconnected(players.getFirst(), List.of(guest));
                    return new ReturnPoint.Landing(true, 0, true, false);
                }, gate -> fail(), p -> fail()), left::add);
        assertFalse(siege.resume(one, siege.battleId(), List.of(returned, guest)));
        assertTrue(siege.paused());
        assertTrue(right.getLast().paused());
        assertEquals(entrance, siege.expeditions().entrances().get(one));
        assertTrue(siege.resume(one, siege.battleId(), players));
    }

    @Test
    void aPauseDuringTheBackupSearchPreventsBuildingAPlatform() {
        win();
        var spawn = new Cell(0, 68, 0);
        assertFalse(siege.leaveMine(one, spawn, p -> {
            if (p.feet().equals(spawn)) assertTrue(siege.pauseIfNeeded(List.of()));
            return ReturnPoint.Landing.BLOCKED;
        }, gate -> {
            assertEquals(entrance, gate, "no platform at spawn during pause");
            return new ReturnPoint.Surface(null, false);
        }, p -> fail()));
        assertTrue(siege.paused());
        assertEquals(entrance, siege.expeditions().entrances().get(one));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void resumingDuringRenewalReturnsRedirectedPlayersImmediately(boolean preparation) {
        win();
        if (preparation) siege.advanceVote(1200, players, n -> 0);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertEquals(Siege.MineLogin.RETURN_TO_ENTRY, siege.resumeMine(one, 0, entrance));
        var landings = new ArrayList<ReturnPoint>();
        var returned = Participant.online(one, Siege.Dimension.OVERWORLD, true, false, false,
                () -> siege.leaveMine(one, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                        gate -> fail(), landings::add), left::add);
        siege.onJoin(returned);
        assertTrue(landings.isEmpty());
        assertTrue(siege.resume(one, siege.battleId(), List.of(returned)));
        assertEquals(List.of(new ReturnPoint(Siege.Dimension.OVERWORLD, entrance)), landings);
        assertEquals(preparation ? Siege.Stage.PREPARATION : Siege.Stage.REWARD, left.getLast().view().stage());
    }

    @Test
    void whenTheBorderRetiresTheGateTheMinerCanStillLeaveAndTheNextMineCanOpen() {
        win();
        var spawn = new Cell(0, 68, 0);
        var landings = new ArrayList<ReturnPoint>();
        assertTrue(siege.leaveMine(one, spawn, p -> Math.abs(p.feet().x()) <= 16
                        ? new ReturnPoint.Landing(true, 0, true, false) : ReturnPoint.Landing.BLOCKED,
                gate -> new ReturnPoint.Surface(null, false), landings::add));
        assertEquals(List.of(new ReturnPoint(Siege.Dimension.OVERWORLD, spawn)), landings);
        assertTrue(siege.renewMine(Set.of(), List.of(), this::create));
    }

    @Test
    void closingMineSendsEachMinerToTheirOwnGateOnlyAfterLoading() {
        win();
        var destinations = new HashMap<UUID, ReturnPoint>();
        assertFalse(siege.leaveMine(one, core, p -> new ReturnPoint.Landing(true, 0, false, false),
                gate -> fail(), p -> fail("destination still loading")));
        for (var player : players) {
            var id = player.id();
            assertTrue(siege.leaveMine(id, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                    gate -> fail(), p -> destinations.put(id, p) == null));
        }
        assertEquals(new ReturnPoint(Siege.Dimension.OVERWORLD, entrance), destinations.get(one));
        assertEquals(new ReturnPoint(Siege.Dimension.OVERWORLD, core), destinations.get(two));
        assertTrue(siege.expeditions().entrances().isEmpty());
        assertTrue(siege.renewMine(Set.of(), List.of(), this::create));
    }

    @Test
    void voteCanFinishButPreparationWaitsForTheNewMine() {
        win();
        assertEquals(Expeditions.Result.CLOSED, siege.useGate(one, Siege.Dimension.OVERWORLD, entrance,
                org.mockito.Mockito.mock(Expeditions.Travel.class)));
        siege.advanceVote(1200, players, n -> 0);
        var preparing = siege.view().orElseThrow();
        assertEquals(Siege.Stage.PREPARATION, preparing.stage());
        assertFalse(siege.ready(one, siege.battleId(), true, players));
        assertFalse(siege.ready(two, siege.battleId(), true, players));
        assertFalse(siege.advance(preparing.ticksLeft(), players));
        assertEquals(preparing, siege.view().orElseThrow());
        assertEquals(preparing, left.getLast().view());
        assertEquals(left.getLast(), right.getLast());
        assertTrue(siege.renewMine(Set.of(), List.of(), this::create));
        checkBothEntrances(1);
        assertFalse(siege.advance(1, players));
        assertEquals(preparing.ticksLeft() - 1, siege.view().orElseThrow().ticksLeft());
        assertFalse(siege.advance(19, players));
        assertEquals(preparing.ticksLeft() - 20, left.getLast().view().ticksLeft());
        assertEquals(left.getLast(), right.getLast());
        assertTrue(siege.advance(preparing.ticksLeft() - 20, players));
    }

    @Test
    void theSurvivorGetsANewMineWhileTheirAllyIsStillOnTheDeathScreen() {
        class Connection implements Expeditions.Connection {
            Siege.Dimension level = Siege.Dimension.MINING;
            boolean dead;
            boolean removed;
            boolean accepting;
            public Siege.Dimension dimension() { return level; }
            public boolean dead() { return dead; }
            public boolean removed() { return removed; }
            public void bind(Siege.Dimension target) {
                if (accepting) level = target;
            }
        }
        var miner = new Connection();
        var survivor = new Connection();
        survivor.level = Siege.Dimension.OVERWORLD;
        var connected = List.of(miner, survivor);
        var online = List.of(new Participant(one, Siege.Dimension.MINING, false, false, n -> {}), players.getLast());
        assertTrue(siege.advance(wave.preparationTicks(), online));
        var mob = new UUID(3, 1);
        siege.deploy(group -> mob);
        siege.enemyDied(mob, online);
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        siege.advanceVote(1200, online, n -> 0);
        int ticks = siege.view().orElseThrow().ticksLeft();

        miner.accepting = true;
        assertFalse(siege.renewMine(Set.of(), connected, this::create));
        miner.dead = true;
        assertFalse(siege.renewMine(Set.of(), connected, this::create));
        miner.removed = true;
        assertFalse(siege.renewMine(Set.of(one), connected, this::create));
        assertEquals(Siege.Dimension.MINING, miner.level);
        miner.accepting = false;
        assertFalse(siege.renewMine(Set.of(), connected, this::create));
        assertTrue(opened.isEmpty());
        assertFalse(siege.advance(ticks, online));

        miner.accepting = true;
        assertTrue(siege.renewMine(Set.of(), connected, this::create));
        assertEquals(Siege.Dimension.OVERWORLD, miner.level);
        assertTrue(miner.dead && miner.removed);
        assertEquals(List.of(1L), opened);
        assertTrue(siege.advance(ticks, online));
        assertEquals(Set.of(two), siege.view().orElseThrow().defenders());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void immediateRewardOnResumeOrLoginStillReturnsTheMinerBeforeTheNextTick(boolean resume) {
        win();
        assertTrue(siege.vote(1, one, WaveRewards.Bonus.HEART, players, n -> fail()));
        assertFalse(siege.disconnected(players.getFirst(), List.of(players.getLast())));
        if (resume) assertTrue(siege.disconnected(players.getLast(), List.of()));
        assertEquals(Siege.MineLogin.RETURN_TO_ENTRY, siege.resumeMine(one, 0, entrance));
        var landings = new ArrayList<ReturnPoint>();
        var returned = Participant.online(one, Siege.Dimension.OVERWORLD, true, false, false, true,
                () -> siege.leaveMine(one, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                        gate -> fail(), landings::add), left::add);
        var present = List.of(returned);
        left.clear();
        siege.onJoin(returned, present);
        if (resume) {
            assertTrue(landings.isEmpty());
            assertTrue(siege.resume(one, siege.battleId(), present));
        }
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
        assertEquals(1, left.stream().filter(Participant.Notice::rewardResult).count());
        assertEquals(1, siege.view().orElseThrow().rewards().count(WaveRewards.Bonus.HEART));
        assertEquals(List.of(new ReturnPoint(Siege.Dimension.OVERWORLD, entrance)), landings);
        assertFalse(siege.expeditions().entrances().containsKey(one));
    }
}
