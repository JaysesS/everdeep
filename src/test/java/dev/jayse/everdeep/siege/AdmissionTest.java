package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Siege.Admission.*;
import static org.junit.jupiter.api.Assertions.*;

class AdmissionTest {
    private final Cell center = new Cell(3, 61, 6);
    private final Wave wave = new Wave(4, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(center, 900, wave));
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant.Notice> guest = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final Participant late = new Participant(new UUID(1, 3), Siege.Dimension.OVERWORLD, true, false, guest::add);
    private final List<Participant> team = List.of(one, two, late);

    @Test
    void deathUpdatesThePersonalStatusBeforeAnotherBattleEventOrReconnect() {
        siege.advance(wave.preparationTicks(), List.of(one, two));
        assertEquals(DEFENDER, right.getLast().view().admission(two.id()));
        assertTrue(siege.defenderDied(two));
        assertEquals(OBSERVER, right.getLast().view().admission(two.id()));
        assertTrue(right.getLast().announcement());
    }

    @Test
    void guestWhoMissedTheDefeatSeesTheEndOfWaitingWithoutBeingMarkedForLoss() {
        siege.advance(wave.preparationTicks(), List.of(one));
        siege.onJoin(late);
        assertEquals(WAITING, guest.getLast().view().admission(late.id()));
        assertFalse(siege.disconnected(late, List.of(one)));
        guest.clear();
        assertTrue(siege.defenderDied(one.id()));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(List.of(one)));
        siege.onJoin(late);
        assertEquals(1, guest.size());
        assertTrue(left.getLast().announcement());
        assertTrue(guest.getLast().announcement());
        assertEquals(new Participant.Notice(left.getLast().view(), Participant.Event.DEFEAT_RECAP), guest.getLast());
        assertEquals(DEFEATED, guest.getLast().view().admission(late.id()));
        assertFalse(siege.pendingReturns().contains(late.id()));
    }

    @Test
    void formerDefenderAndNewcomerSeeTheSameBattleWithDifferentPermissions() {
        siege.advance(wave.preparationTicks(), List.of(one, two));
        assertFalse(siege.disconnected(one, List.of(two)));
        assertFalse(siege.pauseIfNeeded(List.of(two)));
        siege.onJoin(late);
        siege.onJoin(one);
        siege.defenderDied(two.id());
        for (var player : team) siege.onJoin(player);
        assertEquals(DEFENDER, left.getLast().view().admission(one.id()));
        assertEquals(OBSERVER, right.getLast().view().admission(two.id()));
        assertEquals(WAITING, guest.getLast().view().admission(late.id()));
        assertEquals(left.getLast().view(), right.getLast().view());
        assertEquals(left.getLast().view(), guest.getLast().view());
        assertTrue(siege.offerRepair(one, center, late.id(), false).isPresent());
        assertTrue(siege.offerRepair(late, center, late.id(), false).isEmpty());
        assertFalse(siege.openStorage(late, center, two.id()));
        assertFalse(siege.disconnected(late, List.of(one, two)));
        siege.onJoin(late);
        assertEquals(WAITING, guest.getLast().view().admission(late.id()));
        assertEquals(Set.of(one.id(), two.id()), guest.getLast().view().defenders());

        var enemy = new UUID(9, 9);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertTrue(siege.revive(two.id(), center, p -> new ReturnPoint.Landing(true, 0, true, false), origin -> fail(), p -> true));
        assertTrue(siege.openVote(team));
        assertEquals(VOTER, left.getLast().view().admission(one.id()));
        assertEquals(WAITING, guest.getLast().view().admission(late.id()));
        assertFalse(siege.vote(4, late.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        assertFalse(siege.openStorage(late, center, two.id()));
        assertTrue(siege.vote(4, one.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        assertTrue(siege.vote(4, two.id(), WaveRewards.Bonus.CORE, team, n -> fail()));
        assertEquals(PREPARING, guest.getLast().view().admission(late.id()));
        assertEquals(3, guest.getLast().view().wave().participants());
        assertTrue(siege.renewMine(Set.of(), List.of(), n ->
                new MiningPortals.Platform(center, MiningPortalsTest.READY)));
        assertTrue(siege.openStorage(late, center, two.id()));
        assertTrue(siege.ready(late.id(), siege.battleId(), true, team));
        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        assertEquals(DEFENDER, guest.getLast().view().admission(late.id()));
        assertEquals(5, guest.getLast().view().wave().number());
    }
}
