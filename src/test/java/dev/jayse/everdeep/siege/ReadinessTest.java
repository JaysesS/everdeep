package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ReadinessTest {
    private final Cell center = new Cell(34, 70, -51);
    private final UUID builder = new UUID(10, 1);
    private final UUID miner = new UUID(10, 2);
    private final List<Participant.Notice> home = new ArrayList<>();
    private final List<Participant.Notice> away = new ArrayList<>();
    private final Participant first = new Participant(builder, Siege.Dimension.OVERWORLD, true, false, home::add);
    private final Participant second = new Participant(miner, Siege.Dimension.MINING, true, false, away::add);
    private final List<Participant> online = List.of(first, second);

    private Siege preparation(int wave) {
        return new Siege(ZOMBIES, Siege.View.preparation(center, 400, Wave.announce(wave, 2, center, ZOMBIES)), 37);
    }

    @ParameterizedTest
    @CsvSource({"1,18", "2,3", "6,3", "11,18"})
    void firstModelMinutesLeftAfterTwelveMinutes(int wave, int minutesLeft) {
        var siege = preparation(wave);
        assertFalse(siege.advance(12 * 1200, online));
        assertTrue(siege.ready(builder, 37, true, online));
        assertEquals(minutesLeft * 1200, home.getLast().view().ticksLeft());
        assertEquals(home, away);
        assertTrue(siege.ready(builder, 37, false, online));
        assertTrue(siege.ready(builder, 37, true, online));
        assertTrue(siege.ready(miner, 37, true, online));
        assertEquals(Siege.Stage.BATTLE, home.getLast().view().stage());
        assertEquals(home, away);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 6, 11})
    void twoWorldsConfirmTheAnnouncedWave(int wave) {
        var siege = preparation(wave);
        var announced = siege.view().orElseThrow().wave();
        assertFalse(siege.advance(1, online));
        assertTrue(siege.ready(builder, 37, true, online));
        assertTrue(siege.ready(builder, 37, false, online));
        assertTrue(siege.readyPlayers().isEmpty());
        assertTrue(siege.ready(builder, 37, true, online));
        assertEquals(Set.of(builder), siege.readyPlayers());
        assertEquals(Siege.Stage.PREPARATION, home.getLast().view().stage());
        assertEquals(announced.preparationTicks() - 1, home.getLast().view().ticksLeft());
        assertEquals(home, away);

        assertTrue(siege.ready(miner, 37, true, online));
        assertFalse(siege.ready(miner, 37, true, online));
        assertFalse(siege.advance(1, online));
        var battle = siege.view().orElseThrow();
        assertEquals(Siege.Stage.BATTLE, battle.stage());
        assertEquals(0, battle.ticksLeft());
        assertEquals(announced, battle.wave());
        assertEquals(Set.of(builder, miner), battle.defenders());
        assertTrue(siege.readyPlayers().isEmpty());
        assertEquals(battle, home.getLast().view());
        assertEquals(1, home.stream().filter(Participant.Notice::announcement).count());
        assertEquals(home, away);
    }

    @Test
    void noReadyStateSurvivesADeathOrAFastReconnectDuringTheExtendedTimer() {
        var siege = preparation(11);
        siege.advance(1, online);
        int before = siege.view().orElseThrow().ticksLeft();
        assertTrue(siege.ready(miner, 37, true, online));
        assertFalse(siege.disconnected(second, List.of(first)));
        siege.onJoin(second);
        assertTrue(siege.ready(builder, 37, true, online));
        assertEquals(Set.of(builder), siege.readyPlayers());
        assertEquals(before, away.getLast().view().ticksLeft());
        assertEquals(home.getLast().view(), away.getLast().view());

        assertFalse(siege.defenderDied(builder));
        assertTrue(siege.readyPlayers().isEmpty());
        assertTrue(siege.ready(miner, 37, true, online));
        assertEquals(Siege.Stage.PREPARATION, siege.view().orElseThrow().stage());
        var restored = new Siege(ZOMBIES, siege.view().orElseThrow(), 37);
        assertTrue(restored.readyPlayers().isEmpty());
        assertFalse(restored.advance(1, online));
    }

    @Test
    void noLivingPlayersCannotStartAndAtZeroTheNextRespawnStartsTheBattle() {
        var siege = preparation(6);
        var dead = new Participant(miner, Siege.Dimension.NETHER, false, false, away::add);
        var watching = new Participant(builder, Siege.Dimension.OVERWORLD, true, true, home::add);
        var waiting = List.of(dead, watching);
        assertFalse(siege.ready(miner, 37, true, waiting));
        assertFalse(siege.ready(builder, 37, true, waiting));
        int duration = siege.view().orElseThrow().ticksLeft();
        assertFalse(siege.advance(duration, List.of()));
        assertEquals(duration, siege.view().orElseThrow().ticksLeft());
        var respawned = new Participant(miner, Siege.Dimension.OVERWORLD, true, false, away::add);
        assertTrue(siege.openStorage(respawned, center, builder));
        siege.closeStorage(miner);
        assertTrue(siege.offerRepair(respawned, center, builder, false).isPresent());
        siege.closeRepair(miner);
        assertFalse(siege.advance(duration, waiting));
        assertEquals(0, siege.view().orElseThrow().ticksLeft());
        assertFalse(siege.canStayInMine(0));
        assertFalse(siege.openStorage(respawned, center, builder));
        assertTrue(siege.offerRepair(respawned, center, builder, false).isEmpty());
        assertFalse(siege.ready(miner, 37, true, online));
        assertTrue(siege.advance(1, List.of(respawned, watching)));
        assertEquals(Set.of(miner), siege.view().orElseThrow().defenders());
    }

    @Test
    void aWaveFromAnOldSiegeAndAPlatformStillUnderConstructionCannotStartTheBattle() {
        var siege = preparation(1);
        assertFalse(siege.ready(miner, 36, true, online));
        assertFalse(siege.ready(miner, 37, true, List.of(first)));
        siege.restoreExpeditions(new Expeditions(36, 37, null, Map.of()));
        assertFalse(siege.ready(builder, 37, true, online));
        int duration = siege.view().orElseThrow().ticksLeft();
        assertFalse(siege.advance(duration, online));
        assertTrue(siege.readyPlayers().isEmpty());
        assertEquals(duration, siege.view().orElseThrow().ticksLeft());
    }

    @ParameterizedTest
    @CsvSource({"2,false", "2,true", "6,false", "6,true", "11,false", "11,true"})
    void finalTickAndReadinessHaveOneWinnerAndAStaleRepairCostsNothing(int wave, boolean timerFirst) {
        var siege = preparation(wave);
        var announced = siege.view().orElseThrow().wave();
        assertFalse(siege.advance(announced.preparationTicks() - 1, online));
        assertTrue(siege.ready(builder, 37, true, online));
        assertTrue(siege.ready(builder, 37, false, online));
        assertTrue(siege.readyPlayers().isEmpty());
        assertEquals(1, home.getLast().view().ticksLeft());
        assertEquals(home, away);
        siege.offerRepair(first, center, miner, false).orElseThrow();
        assertTrue(siege.ready(builder, 37, true, online));
        if (timerFirst) assertTrue(siege.advance(1, online));
        assertEquals(!timerFirst, siege.ready(miner, 37, true, online));
        assertFalse(siege.advance(1, online));
        assertEquals(CoreRepair.Result.CLOSED, siege.repair(builder, miner, CoreRepair.Payment.DIAMOND, p -> fail(), online));
        assertEquals(400, siege.view().orElseThrow().health());
        assertEquals(1, home.stream().filter(Participant.Notice::announcement).count());
        assertEquals(Siege.Stage.BATTLE, home.getLast().view().stage());
        assertEquals(announced, home.getLast().view().wave());
        assertEquals(home, away);
    }

    @Test
    void onlyLivingOnlinePlayersCountRegardlessOfDimension() {
        for (var dimension : Siege.Dimension.values()) {
            var siege = preparation(6);
            var traveller = new Participant(miner, dimension, true, false, away::add);
            var players = List.of(first, traveller);
            siege.ready(miner, 37, true, players);
            assertFalse(siege.advance(1, players));
            assertTrue(siege.advance(1, List.of(traveller)));
            assertEquals(Set.of(miner), siege.view().orElseThrow().defenders());
        }
    }

    @Test
    void afterWinningTenTheReturningMinerMustConfirmAgainForEleven() {
        var bossWave = new Wave(10, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 700, bossWave));
        long previous = siege.battleId();
        siege.ready(builder, previous, true, online);
        siege.ready(miner, previous, true, online);
        var enemy = new UUID(2, 9);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.defenderDied(miner));
        assertTrue(siege.enemyDied(enemy, online));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(online));
        assertTrue(siege.revive(miner, center, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> true));
        assertTrue(siege.openVote(online));
        siege.advanceVote(siege.view().orElseThrow().ticksLeft(), online, bound -> 0);
        assertTrue(siege.renewMine(Set.of(), List.of(), generation ->
                new MiningPortals.Platform(new Cell(0, 90, 0), MiningPortalsTest.READY)));
        assertFalse(siege.disconnected(second, List.of(first)));
        siege.onJoin(second);
        assertEquals(11, away.getLast().view().wave().number());
        int duration = away.getLast().view().wave().preparationTicks();
        assertEquals(duration, away.getLast().view().ticksLeft());
        assertFalse(siege.ready(miner, previous, true, online));
        assertTrue(siege.ready(builder, siege.battleId(), true, online));
        assertFalse(siege.advance(20, online));
        assertEquals(duration - 20, home.getLast().view().ticksLeft());
        assertEquals(home.getLast().view(), away.getLast().view());
        assertEquals(Set.of(builder), siege.readyPlayers());
    }
}
