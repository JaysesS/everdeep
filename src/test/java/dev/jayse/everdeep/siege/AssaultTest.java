package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AssaultTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final UUID first = new UUID(1, 1);
    private final UUID second = new UUID(1, 2);
    private final UUID mob = new UUID(2, 1);
    private final UUID ordinary = new UUID(3, 1);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(first, Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(second, Siege.Dimension.OVERWORLD, true, false, right::add));
    private final Wave wave = Wave.announce(1, 2, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Assault enemy = new Assault(mob, -3.5, 70, 48.5);

    @BeforeEach
    void start() {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> mob));
    }

    private Assault.Defender at(UUID player, double distanceFromCore, boolean visible) {
        return new Assault.Defender(player, -3.5, 70, distanceFromCore + 0.5, visible, true, false, false);
    }

    @Test
    void aWallHidesTheNearerPlayerAndBothRadiiIncludeTheirBoundary() {
        var hidden = at(first, 49, false);
        var visible = at(second, 64, true);
        var players = List.of(hidden, visible);
        assertTrue(siege.aim(19, enemy, players).isEmpty());
        assertEquals(second, siege.aim(20, enemy, players).orElseThrow().defender());
        var outside = List.of(hidden, at(second, 64.01, true));
        var pursuing = new Assault(mob, -3.5, 70, 60.5);
        assertTrue(siege.aim(40, pursuing, outside).orElseThrow().atCore());
        assertTrue(siege.aim(60, pursuing, outside).orElseThrow().atCore());
        assertEquals(second, siege.aim(80, pursuing, players).orElseThrow().defender());
    }

    @Test
    void closestVisibleDefenderWinsAndEqualDistancesUseTheSameIdInEitherOrder() {
        var a = at(first, 42, true);
        var b = at(second, 54, true);
        assertEquals(first, siege.aim(20, enemy, List.of(b, a)).orElseThrow().defender());
        assertEquals(first, siege.aim(40, enemy, List.of(a, b)).orElseThrow().defender());
        assertEquals(second, siege.aim(60, enemy, List.of(a, at(second, 52, true))).orElseThrow().defender());
        assertTrue(siege.aim(80, enemy, List.of(at(first, 31.99, true))).orElseThrow().atCore());
    }

    @Test
    void ordinaryMobsAndDefeatedOrPausedAttackersDoNotReceiveOrders() {
        var players = List.of(at(first, 50, true));
        assertTrue(siege.aim(20, new Assault(ordinary, -3.5, 70, 48.5), players).isEmpty());
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.aim(40, enemy, players).isEmpty());
        assertTrue(siege.resume(first, siege.battleId(), team));
        assertTrue(siege.enemyDied(mob, team));
        assertTrue(siege.aim(60, enemy, players).isEmpty());
    }

    @Test
    void aLatecomerAndAFallenOrDisconnectedDefenderCannotDistractAnEnemy() {
        var late = new UUID(1, 3);
        assertTrue(siege.defenderDied(first));
        var players = List.of(at(late, 49, true), at(first, 50, true), at(second, 51, true));
        assertEquals(second, siege.aim(20, enemy, players).orElseThrow().defender());
        assertTrue(siege.disconnected(team.getLast(), List.of()));
        assertTrue(siege.aim(40, enemy, players).isEmpty());
    }

    @Test
    void aRejoiningDefenderMustBeVisibleAgainAtTheNextCheck() {
        var players = List.of(at(first, 49, true), at(second, 50, true));
        assertEquals(first, siege.aim(20, enemy, players).orElseThrow().defender());
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        assertEquals(second, siege.aim(40, enemy, players).orElseThrow().defender());
        assertTrue(siege.disconnected(team.getLast(), List.of()));
        siege.onJoin(team.getFirst());
        assertTrue(siege.aim(60, enemy, players).isEmpty());
        assertTrue(siege.resume(first, siege.battleId(), List.of(team.getFirst())));
        assertTrue(siege.aim(80, enemy, List.of(at(first, 49, false), at(second, 50, true))).orElseThrow().atCore());
        assertEquals(first, siege.aim(100, enemy, players).orElseThrow().defender());
    }

    @Test
    void aBowChoosesTheShortestWalkToAClearShotRatherThanTheNearestCellToTheTarget() {
        var aim = siege.aim(20, enemy, List.of(at(second, 64, true))).orElseThrow();
        var start = new Cell(-4, 70, 48);
        var blocked = new Cell(-4, 70, 49);
        var high = new Cell(-4, 71, 49);
        var far = new Cell(-4, 70, 51);
        var clear = new Cell(-3, 70, 50);
        var wall = new Cell(-4, 70, 50);
        var steps = Map.of(start, List.of(high, blocked), high, List.of(start),
                blocked, List.of(start, wall, clear), wall, List.of(far));
        var route = aim.firingPath(start, 16, cell -> steps.getOrDefault(cell, List.of()), Cell::y,
                cell -> !cell.equals(blocked) && !cell.equals(wall));
        assertEquals(List.of(start, blocked, clear), route);
        assertTrue(aim.firingPath(start, 1, cell -> steps.getOrDefault(cell, List.of()), Cell::y,
                cell -> !cell.equals(blocked)).isEmpty());
        assertTrue(aim.firingPath(start, 16, cell -> steps.getOrDefault(cell, List.of()), Cell::y, cell -> false).isEmpty());
        assertFalse(aim.canShootPlayer(-3.5, 70, 48.5));
        assertTrue(aim.canShootPlayer(-3.5, 70, 49.5));
        assertFalse(aim.canShootPlayer(-3.5, 71, 49.5));
    }

    @Test
    void theSameTargetCanRequireACloserStepABowPositionOrAnImmediateAttack() {
        var aim = siege.aim(20, enemy, List.of(at(first, 64, true))).orElseThrow();
        assertEquals(Assault.Action.ADVANCE, aim.order(0, 71, 48, part -> fail(), false, false).action());
        assertEquals(Assault.Action.SEEK_SHOT, aim.order(0, 71, 48, part -> fail(), true, false).action());
        var near = siege.aim(40, enemy, List.of(at(first, 49, true))).orElseThrow();
        assertEquals(Assault.Action.MELEE, near.order(0, 71, 48, part -> fail(), false, true).action());
        assertEquals(Assault.Action.SHOOT, near.order(0, 71, 48, part -> fail(), true, true).action());
        var hidden = siege.aim(60, enemy, List.of(at(first, 49, false))).orElseThrow();
        assertEquals(Assault.Action.SEEK_SHOT, hidden.order(0, 71, 10, part -> false, true, false).action());
        assertEquals(Assault.Action.ADVANCE, hidden.order(0, 71, 10, part -> false, false, false).action());
    }

    @Test
    void anArcherOnBottomSlabsCanShootFromTheFirstReachableCell() {
        var archer = new Assault(mob, 0.5, 70.5, 0.5);
        var target = new Assault.Defender(first, 16.5, 70.5, 0.5, true, true, false, false);
        var aim = siege.aim(20, archer, List.of(target)).orElseThrow();
        var start = new Cell(0, 71, 0);
        var next = new Cell(1, 71, 0);
        assertEquals(List.of(start, next), aim.firingPath(start, 16,
                cell -> List.of(new Cell(cell.x() + 1, 71, 0)),
                cell -> 70.5, cell -> true));
    }

    @Test
    void anArcherUsesOneVisibleCorePartAtFifteenBlocksAndCannotShootThroughAWall() {
        var aim = siege.aim(20, enemy, List.of(at(second, 64, false))).orElseThrow();
        var part = new Cell(-4, 70, 1);
        var start = new Cell(-4, 70, 18);
        var route = aim.firingPath(start, 16,
                cell -> List.of(new Cell(cell.x(), cell.y(), cell.z() - 1)),
                Cell::y, cell -> cell.z() != 16);
        assertEquals(new Cell(-4, 70, 15), route.getLast());
        var out = new CoreAttack(mob, null, -3.5, 71, 17.01, part::equals, true);
        var wall = new CoreAttack(mob, null, -3.5, 71, 10, cell -> false, true);
        var shot = new CoreAttack(mob, null, -3.5, 71, 17, part::equals, true);
        assertTrue(siege.strikeCore(20, List.of(out, wall), team).isEmpty());
        assertEquals(part, siege.strikeCore(40, List.of(shot, shot), team).get(mob));
        assertTrue(siege.strikeCore(41, List.of(shot), team).isEmpty());
        assertEquals(995, left.getLast().view().health());
        assertEquals(left, right);
    }

    @Test
    void whenTheLastOnlineDefenderFallsTheCoreHitDueBeforePauseIsStillPossible() {
        assertFalse(siege.disconnected(team.getFirst(), List.of(team.getLast())));
        assertTrue(siege.defenderDied(second));
        assertTrue(siege.pauseAfterCombat(List.of(), () -> {
            var aim = siege.aim(20, enemy, List.of(at(first, 49, true), at(second, 50, true))).orElseThrow();
            assertTrue(aim.atCore());
            var close = new CoreAttack(mob, aim.defender(), -3.5, 71, 2.5, part -> true);
            assertTrue(siege.strikeCore(20, List.of(close), team).containsKey(mob));
        }));
        assertEquals(995, siege.view().orElseThrow().health());
        assertTrue(siege.aim(40, enemy, List.of()).isEmpty());
    }

    @Test
    void aDefenderProtectsTheCoreUntilHiddenAndBothReceiveTheSameHit() {
        var close = new Assault(mob, -3.5, 70, 2.5);
        for (int tick : List.of(20, 40)) {
            var aim = siege.aim(tick, close, List.of(at(first, 4, tick == 20))).orElseThrow();
            assertEquals(tick == 20 ? first : null, aim.defender());
            var hit = new CoreAttack(mob, aim.defender(), close.x(), 71.5, close.z(), part -> true);
            assertEquals(tick == 40, siege.strikeCore(tick, List.of(hit), team).containsKey(mob));
        }
        assertEquals(995, left.getLast().view().health());
        assertEquals(left, right);
    }

    @Test
    void heightCreativeModeDeathAndSpectatorsAffectTargeting() {
        for (var player : List.of(
                new Assault.Defender(first, -3.5, 86.1, 48.5, true, true, false, false),
                new Assault.Defender(first, -3.5, 70, 48.5, true, true, true, false),
                new Assault.Defender(first, -3.5, 70, 48.5, true, true, false, true),
                new Assault.Defender(first, -3.5, 70, 48.5, true, false, false, false))) {
            assertTrue(siege.aim(20, enemy, List.of(player)).orElseThrow().atCore());
        }
    }
}
