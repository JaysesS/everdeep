package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StrandedTest {
    private final UUID enemy = new UUID(2, 1);
    private final Cell core = new Cell(0, 70, 0);
    private final Cell portal = new Cell(0, 70, -48);
    private final Cell fallback = new Cell(1, 70, -48);
    private final Assault walker = new Assault(enemy, 0.5, 70, -8.5);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add));
    private final List<Cell> exits = new ArrayList<>(List.of(portal));
    private boolean loaded = true;
    private final Wave.Planner planner = TestWaves.dryGround(n -> 0,
            cell -> exits.contains(cell) ? cell : null, (x, z) -> loaded);
    private final Wave wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)), portal, 0);
    private final Siege siege = new Siege(planner, Siege.View.preparation(core, 1000, wave));
    private final long tick = CoreAttack.INTERVAL;
    private final List<Cell> moved = new ArrayList<>();

    @BeforeEach
    void deploy() {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> enemy));
    }

    private Isolation.Space chamber(Cell part) {
        return part.x() == 0 && part.y() >= 70 && part.y() <= 71 && part.z() >= -9 && part.z() <= -7
                ? Isolation.Space.INTERIOR : Isolation.Space.WALL;
    }

    private Assault.Aim aim() {
        return siege.aim(tick, walker, List.of()).orElseThrow();
    }

    @Test
    void aSealedChamberReturnsTheSameLastEnemyToTheNearestFreeExitInTheAnnouncedSector() {
        exits.clear();
        exits.addAll(List.of(fallback, new Cell(0, 70, 48), new Cell(0, 70, -43)));
        assertTrue(siege.returnStranded(tick, aim(), this::chamber, moved::add));
        assertFalse(siege.returnStranded(tick, aim(), this::chamber, moved::add));
        assertEquals(List.of(fallback), moved);
        var battle = siege.view().orElseThrow();
        assertEquals(1, battle.remaining());
        assertEquals(0, battle.assets().coins());
        assertTrue(battle.enemies().contains(enemy));
        assertFalse(siege.deploy(group -> fail()));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        left.clear();
        right.clear();
        team.forEach(siege::onJoin);
        assertEquals(battle, left.getLast().view());
        assertEquals(battle, right.getLast().view());
        assertEquals(Siege.Stage.BATTLE, left.getLast().view().stage());
        assertEquals(left, right);
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertEquals(Siege.Stage.REWARD, left.getLast().view().stage());
        assertEquals(left, right);
    }

    @Test
    void openingAroundACornerOrAnAccessibleDefenderPreventsRelocation() {
        var doorway = new Cell(0, 71, -7);
        assertFalse(siege.returnStranded(tick, aim(),
                part -> doorway.equals(part) ? Isolation.Space.ACCESSIBLE : chamber(part), moved::add));
        var player = new Assault.Defender(team.getFirst().id(), 0.5, 70, -7.5, true, true, false, false);
        var attack = siege.aim(tick, walker, List.of(player)).orElseThrow();
        assertEquals(Assault.Action.MELEE, attack.order(0.5, 71, -8.5, part -> false, false, true).action());
        assertFalse(siege.returnStranded(tick, attack, this::chamber, moved::add));
        assertTrue(moved.isEmpty());
    }

    @Test
    void deferWhileUnloadedPausedOrBlockedAndRetryOnTheNextOrder() {
        var before = aim();
        loaded = false;
        assertFalse(siege.returnStranded(tick, before, this::chamber, moved::add));
        loaded = true;
        exits.clear();
        exits.add(new Cell(0, 70, 48));
        assertFalse(siege.returnStranded(tick, before, this::chamber, moved::add));
        exits.add(portal);
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertFalse(siege.returnStranded(tick, before, this::chamber, moved::add));
        assertTrue(siege.resume(team.getFirst().id(), siege.battleId(), team));
        assertFalse(siege.returnStranded(tick + 1, aim(), this::chamber, moved::add));
        assertTrue(siege.returnStranded(tick + CoreAttack.INTERVAL, aim(), this::chamber, moved::add));
        assertEquals(List.of(portal), moved);
    }

    @Test
    void unknownSectionsAndTheRouteThroughAnOrdinaryFloorKeepTheEnemyInPlace() {
        var floor = new Cell(0, 69, -8);
        var outside = new Cell(0, 68, -8);
        for (var edge : List.of(Isolation.Space.UNKNOWN, Isolation.Space.ACCESSIBLE)) {
            assertFalse(siege.returnStranded(tick, aim(), part -> {
                if (floor.equals(part)) return Isolation.Space.block(1.5F, true);
                if (outside.equals(part)) return edge;
                return chamber(part);
            }, moved::add));
        }
        assertTrue(moved.isEmpty());
        assertTrue(siege.returnStranded(tick, aim(), part -> floor.equals(part)
                ? Isolation.Space.block(-1, true) : chamber(part), moved::add));
        assertEquals(List.of(portal), moved);
    }

    @Test
    void theLastEnemyWaitsAtBedrockAndTakesANewPassageAsSoonAsItOpens() {
        var obstacle = new Cell(0, 70, -8);
        var through = new Route(List.of(), List.of(obstacle), 3);
        var opening = new Cell(1, 70, -8);
        var around = new Route(List.of(opening), List.of(), 4);
        var world = mock(Breach.World.class);
        when(world.block(obstacle)).thenReturn(Breach.Block.of("minecraft:bedrock", -1));
        var closed = new Route.Options(walker, List.of(through), Map.of(), part -> true);
        assertTrue(siege.routes(tick, List.of(closed), world).isEmpty());
        assertFalse(siege.returnStranded(tick, aim(), c -> Isolation.Space.ACCESSIBLE, moved::add));
        assertEquals(1, siege.view().orElseThrow().remaining());
        var open = new Route.Options(walker, List.of(through), Map.of(opening, around), part -> true);
        assertEquals(around, siege.routes(tick + CoreAttack.INTERVAL, List.of(open), world).get(enemy));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertEquals(left, right);
        assertTrue(moved.isEmpty());
    }
}
