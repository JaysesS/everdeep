package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class TrapTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell start = new Cell(0, 70, 7);
    private final Cell plate = new Cell(0, 70, 5);
    private final Cell corner = new Cell(4, 70, 5);
    private final Route shortWay = new Route(List.of(plate), List.of(), 8);
    private final Route safeWay = new Route(List.of(corner), List.of(), 11);
    private final Wave wave = Wave.announce(1, 1, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Assault walker = new Assault(new UUID(2, 1), 0.5, 70, 7.5);

    @BeforeEach
    void start() {
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
        siege.advance(wave.preparationTicks(), List.of(player));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
    }

    private Route choose(long tick, Wave.Enemy enemy, boolean visible) {
        var traps = Traps.forEnemy(enemy, cell -> visible && plate.equals(cell));
        var choices = new Route.Options(walker, List.of(safeWay), Map.of(plate, shortWay), cell -> true, traps.from(start));
        return siege.routes(tick, List.of(choices), null).get(walker.enemy());
    }

    @ParameterizedTest
    @EnumSource(value = Wave.Enemy.class, names = {"ZOMBIE", "SPIDER", "SKELETON"})
    void onlyASkeletonChangesDirectionWhenTheTrapBecomesVisible(Wave.Enemy enemy) {
        assertEquals(shortWay, choose(20, enemy, false));
        assertEquals(enemy == Wave.Enemy.SKELETON ? safeWay : shortWay, choose(40, enemy, true));
        assertEquals(shortWay, choose(60, enemy, false));
    }

    @Test
    void anotherEnemyCanReportAPassageButCannotRevealItsHiddenTrap() {
        var scout = new Assault(new UUID(2, 2), 1.5, 70, 6.5);
        var report = new Route.Options(scout, List.of(), Map.of(), plate::equals, new Traps(plate::equals, 4).from(start));
        var choices = new Route.Options(walker, List.of(safeWay), Map.of(plate, shortWay), cell -> false,
                Traps.forEnemy(Wave.Enemy.SKELETON, cell -> false).from(start));
        assertEquals(shortWay, siege.routes(20, List.of(choices, report), null).get(walker.enemy()));
    }

    @Test
    void theWarningAppliesOnceEvenIfAPathCrossesTwoTriggerCells() {
        var wire = new Cell(0, 70, 6);
        var both = new Route(List.of(wire, plate), List.of(), 8);
        var longWay = new Route(List.of(corner), List.of(), 14);
        var choices = new Route.Options(walker, List.of(both, longWay), Map.of(), cell -> true,
                new Traps(cell -> !cell.equals(corner), 4).from(start));
        assertEquals(both, siege.routes(20, List.of(choices), null).get(walker.enemy()));
    }

    @Test
    void aTripwireAboveTheLandingIsStillAtHeadHeightBeforeTheDrop() {
        var aim = siege.aim(20, walker, List.of()).orElseThrow();
        var landing = new Cell(1, 69, 7);
        var wire = new Cell(1, 71, 7);
        var side = new Cell(-1, 70, 7);
        var end = new Cell(-2, 70, 7);
        var down = new Route(List.of(landing), List.of(), 8);
        var safe = new Route(List.of(side, end), List.of(), 11);
        var graph = Map.of(start, List.of(landing, side), side, List.of(end));
        var traps = Traps.forEnemy(Wave.Enemy.SKELETON, feet -> wire.equals(feet)
                || wire.equals(new Cell(feet.x(), feet.y() + 1, feet.z())));
        var options = new Route.Options(walker, List.of(down, safe), Map.of(), cell -> true, traps.from(start));
        assertAll(
                () -> assertEquals(safe, siege.routes(20, List.of(options), null).get(walker.enemy())),
                () -> assertEquals(List.of(start, side, end), aim.firingPath(start, 16, graph::get, Cell::y,
                        cell -> cell.equals(landing) || cell.equals(end), traps, 5)));
    }

    @Test
    void aDiagonalStepWouldClipTheCornerOfAVisiblePlate() {
        var aim = siege.aim(20, walker, List.of()).orElseThrow();
        var danger = new Cell(0, 70, 6);
        var around = new Cell(1, 70, 7);
        var end = new Cell(1, 70, 6);
        var ground = Map.of(start, List.of(end, around), around, List.of(end));
        var diagonal = new Route(List.of(end), List.of(), Math.sqrt(2));
        var safe = new Route(List.of(around, end), List.of(), 2);
        var traps = Traps.forEnemy(Wave.Enemy.SKELETON, danger::equals);
        var options = new Route.Options(walker, List.of(diagonal, safe), Map.of(), cell -> true, traps.from(start));
        assertAll(
                () -> assertEquals(safe, siege.routes(20, List.of(options), null).get(walker.enemy())),
                () -> assertEquals(List.of(start, around, end),
                        aim.firingPath(start, 16, ground::get, Cell::y, end::equals, traps, 1)));
    }

    @Test
    void whenSeekingAShotTheArcherCanAvoidTheSamePlateButDoesNotLoseItsOnlyPath() {
        var aim = siege.aim(20, walker, List.of()).orElseThrow();
        var firing = new Cell(0, 70, 4);
        var ground = Map.of(start, List.of(plate, corner), plate, List.of(firing), corner, List.of(firing));
        var shortest = List.of(start, plate, firing);
        var safe = List.of(start, corner, firing);
        var traps = Traps.forEnemy(Wave.Enemy.SKELETON, plate::equals);
        assertEquals(shortest, aim.firingPath(start, 16, ground::get, Cell::y, firing::equals, Traps.NONE, 2));
        assertEquals(safe, aim.firingPath(start, 16, ground::get, Cell::y, firing::equals, traps, 2));
        assertEquals(shortest, aim.firingPath(start, 4, ground::get, Cell::y, firing::equals, traps, 2));
        assertEquals(shortest, aim.firingPath(start, 16, ground::get, Cell::y, firing::equals, traps, 1));
    }

    @Test
    void thePenaltyAffectsTheChoiceButDoesNotSlowDownWalking() {
        var other = new Route(List.of(corner), List.of(), 13);
        var choices = new Route.Options(walker, List.of(shortWay, other), Map.of(), cell -> true,
                new Traps(plate::equals, 4).from(start));
        var selected = siege.routes(20, List.of(choices), null).get(walker.enemy());
        assertEquals(shortWay, selected);
        assertEquals(8, selected.walkingSeconds());
    }
}
