package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class RouteTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell gate = new Cell(0, 70, 8);
    private final Cell wall = new Cell(1, 70, 8);
    private final Cell gap = new Cell(-4, 70, 8);
    private final Cell corner = new Cell(9, 70, 8);
    private final Wave wave = Wave.announce(1, 2, core, ZOMBIES);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final List<Participant> team = List.of(member(1), member(2));
    private final Assault walker = new Assault(new UUID(2, 1), 0.5, 70, 9.5);
    private final Route gates = new Route(List.of(), List.of(gate), 5);
    private final Route stone = new Route(List.of(), List.of(wall), 5);
    private final Route around = new Route(List.of(corner), List.of(), 15);
    private final Route shortcut = new Route(List.of(gap), List.of(), 8);
    private final Map<Cell, Breach.Block> terrain = new HashMap<>();
    private final List<Cell> damaged = new ArrayList<>();
    private final Breach.World world = new Breach.World() {
        public boolean upperDoor(Cell part) {
            return part.equals(new Cell(gate.x(), gate.y() + 1, gate.z())) && terrain.containsKey(part);
        }

        public Breach.Block block(Cell part) {
            return terrain.get(part);
        }

        public void damaged(Cell part, Breach.Damage damage) {
            damaged.add(part);
        }

        public void clearDamage(Cell part) {}

        public boolean removeWithoutDrops(Cell part) {
            return terrain.remove(part) != null;
        }
    };

    private static Participant member(long id) {
        return new Participant(new UUID(1, id), Siege.Dimension.OVERWORLD, true, false, ignored -> {});
    }

    @BeforeEach
    void start() {
        assertTrue(siege.advance(wave.preparationTicks(), team));
        assertTrue(siege.deploy(group -> new UUID(2, siege.view().orElseThrow().deployed() + 1)));
        terrain.put(gate, new Breach.Block("test:gate", 30));
        terrain.put(wall, new Breach.Block("test:wall", 80));
    }

    private Route.Options blind() {
        return new Route.Options(walker, List.of(stone, around, gates),
                terrain.containsKey(gap) ? Map.of() : Map.of(gap, shortcut), cell -> false);
    }

    private Route.Options scout(double distance) {
        var ally = new Assault(new UUID(2, 2), 0.5 - distance, 70, 9.5);
        return new Route.Options(ally, List.of(around), terrain.containsKey(gap) ? Map.of() : Map.of(gap, shortcut),
                cell -> cell.equals(gap));
    }

    @Test
    void aNeighborReportsAnUnseenOpeningAndEveryoneRechecksItWhenClosed() {
        var before = siege.routes(20, List.of(blind()), world).get(walker.enemy());
        assertEquals(gates, before);
        assertTrue(siege.breach(20, List.of(before.blow(walker.enemy()).orElseThrow()), world));
        assertEquals(List.of(gate), damaged);
        assertEquals(gates, siege.routes(40, List.of(scout(16.01), blind()), world).get(walker.enemy()));
        var shared = siege.routes(40, List.of(blind(), scout(16)), world);
        assertEquals(shortcut, shared.get(walker.enemy()));
        assertEquals(shortcut, shared.get(new UUID(2, 2)));
        assertEquals(List.of(gap), shared.get(walker.enemy()).steps());
        assertTrue(shared.get(walker.enemy()).blow(walker.enemy()).isEmpty());
        terrain.put(gap, new Breach.Block("test:wall", 80));
        assertEquals(gates, siege.routes(60, List.of(scout(16), blind()), world).get(walker.enemy()));
        assertEquals(List.of(gate), damaged);
    }

    @Test
    void blowsToDifferentHalvesOfOneDoorCountTogetherWithoutMovingThePointOfContact() {
        var upper = new Cell(gate.x(), gate.y() + 1, gate.z());
        var door = new Breach.Block("minecraft:oak_door", 60);
        terrain.put(gate, door);
        terrain.put(upper, door);
        var higher = new Assault(new UUID(2, 2), 0.5, 71, 10.5);
        var low = new Route(List.of(), List.of(gate, upper), 9 / 4.6);
        var high = new Route(List.of(), List.of(upper), Math.sqrt(101) / 4.6);
        var detour = new Route(List.of(corner), List.of(), 9);
        assertTrue(siege.breach(20, List.of(high.blow(higher.enemy()).orElseThrow(), low.blow(walker.enemy()).orElseThrow()), world));
        assertEquals(50, siege.remaining(gate, door));
        assertEquals(List.of(gate), damaged);
        var below = new Route.Options(walker, List.of(low, detour), Map.of(), cell -> false);
        var above = new Route.Options(higher, List.of(high, detour), Map.of(), cell -> false);
        var routes = siege.routes(40, List.of(above, below), world);
        assertEquals(low, routes.get(walker.enemy()));
        assertEquals(high, routes.get(higher.enemy()));
        assertEquals(upper, routes.get(higher.enemy()).blow(higher.enemy()).orElseThrow().part());
        assertEquals(detour, siege.routes(40, List.of(above), world).get(higher.enemy()));
        assertTrue(siege.breach(40, List.of(low.blow(walker.enemy()).orElseThrow(), high.blow(higher.enemy()).orElseThrow()), world));
        assertEquals(40, siege.remaining(gate, door));
    }

    @Test
    void onlyAttackersStillHittingThisGateAddToItsDamagePerSecond() {
        var partner = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        assertTrue(siege.breach(20, List.of(new Breach.Blow(partner.enemy(), gate),
                new Breach.Blow(walker.enemy(), gate)), world));
        var detour = new Route(List.of(corner), List.of(), 8);
        var choices = new Route.Options(walker, List.of(gates, detour), Map.of(), cell -> false);
        var attacking = new Route.Options(partner, List.of(gates), Map.of(), cell -> false);
        // 5 + 20 / (5 + 5) = 7. Without the partner it would take 9.
        assertEquals(gates, siege.routes(40, List.of(choices, attacking), world).get(walker.enemy()));
        assertEquals(gates, siege.routes(40, List.of(attacking, choices), world).get(walker.enemy()));
        assertEquals(detour, siege.routes(40, List.of(choices), world).get(walker.enemy()));
        var leaving = new Route.Options(partner, List.of(gates, new Route(List.of(gap), List.of(), 6)),
                Map.of(), cell -> false);
        assertEquals(detour, siege.routes(40, List.of(choices, leaving), world).get(walker.enemy()));
        assertEquals(detour, siege.routes(60, List.of(choices, attacking), world).get(walker.enemy()));
        assertTrue(siege.enemyDied(partner.enemy(), team));
        assertEquals(detour, siege.routes(40, List.of(choices, attacking), world).get(walker.enemy()));
    }

    @Test
    void neitherACandidateAlreadyHittingNorAScoutStillWalkingIsCountedTwice() {
        var partner = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        assertTrue(siege.breach(20, List.of(new Breach.Blow(partner.enemy(), gate),
                new Breach.Blow(walker.enemy(), gate)), world));
        var detour = new Route(List.of(corner), List.of(), 7);
        var choices = new Route.Options(walker, List.of(gates, detour), Map.of(), cell -> false);
        var attacking = new Route.Options(partner, List.of(gates), Map.of(), cell -> false);
        assertEquals(detour, siege.routes(40, List.of(choices, attacking), world).get(walker.enemy()));
        var approach = new Route(List.of(corner), List.of(gate), 5);
        var moving = new Route.Options(partner, List.of(approach), Map.of(), cell -> false);
        var longer = new Route(List.of(corner), List.of(), 8);
        choices = new Route.Options(walker, List.of(gates, longer), Map.of(), cell -> false);
        assertEquals(longer, siege.routes(40, List.of(choices, moving), world).get(walker.enemy()));
        assertTrue(approach.blow(partner.enemy()).isEmpty());
    }

    @Test
    void aVerticalOrDeadScoutCannotReportAPassageToTheEntireWave() {
        var ally = new Assault(new UUID(2, 2), 0.5, 86.001, 9.5);
        var tooHigh = new Route.Options(ally, List.of(), Map.of(), cell -> true);
        assertEquals(gates, siege.routes(20, List.of(blind(), tooHigh), world).get(walker.enemy()));
        assertTrue(siege.enemyDied(ally.enemy(), team));
        assertEquals(gates, siege.routes(20, List.of(blind(), scout(1)), world).get(walker.enemy()));
        assertTrue(siege.routes(21, List.of(blind()), world).isEmpty());
    }

    @Test
    void anAttackerReturningToItsOriginalGateCountsAgainForTheNewcomer() {
        var partner = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        var newcomer = new Assault(new UUID(2, 3), 0.5, 70, 10.5);
        terrain.put(gate, new Breach.Block("test:gate", 25));
        terrain.put(wall, new Breach.Block("test:other_gate", 25));
        assertTrue(siege.breach(20, List.of(new Breach.Blow(walker.enemy(), gate),
                new Breach.Blow(partner.enemy(), wall)), world));
        var switchToWall = new Route(List.of(wall), List.of(wall), 6);
        var first = new Route.Options(walker, List.of(gates, switchToWall), Map.of(), cell -> false);
        var second = new Route.Options(partner, List.of(stone, shortcut), Map.of(), cell -> false);
        var third = new Route.Options(newcomer, List.of(gates, shortcut), Map.of(), cell -> false);
        var expected = Map.of(walker.enemy(), gates, partner.enemy(), shortcut, newcomer.enemy(), gates);
        assertEquals(expected, siege.routes(40, List.of(first, second, third), world));
        assertEquals(expected, siege.routes(40, List.of(third, second, first), world));
    }

    @Test
    void twoAttackersConsideringEachOthersGateDoNotBothLeaveForAnEmptyGate() {
        var partner = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        terrain.put(gate, new Breach.Block("test:gate", 25));
        terrain.put(wall, new Breach.Block("test:other_gate", 25));
        assertTrue(siege.breach(20, List.of(new Breach.Blow(walker.enemy(), gate),
                new Breach.Blow(partner.enemy(), wall)), world));
        var switchToWall = new Route(List.of(wall), List.of(wall), 6);
        var switchToGate = new Route(List.of(gate), List.of(gate), 6);
        var first = new Route.Options(walker, List.of(gates, switchToWall), Map.of(), cell -> false);
        var second = new Route.Options(partner, List.of(stone, switchToGate), Map.of(), cell -> false);
        var result = siege.routes(40, List.of(first, second), world);
        assertEquals(result, siege.routes(40, List.of(second, first), world));
        assertEquals(1, result.values().stream().filter(route -> route.steps().isEmpty()).count());
        assertEquals(result.get(walker.enemy()).obstacles(), result.get(partner.enemy()).obstacles());
    }

    @Test
    void aReplacementEndsSharedDamageEvenInTheSamePlace() {
        var partner = new Assault(new UUID(2, 2), 1.5, 70, 9.5);
        assertTrue(siege.breach(20, List.of(new Breach.Blow(partner.enemy(), gate)), world));
        var detour = new Route(List.of(corner), List.of(), 9);
        var choices = new Route.Options(walker, List.of(gates, detour), Map.of(), cell -> false);
        var attacking = new Route.Options(partner, List.of(gates), Map.of(), cell -> false);
        assertEquals(gates, siege.routes(40, List.of(choices, attacking), world).get(walker.enemy()));
        assertTrue(siege.replaced(gate, world));
        assertEquals(detour, siege.routes(40, List.of(choices, attacking), world).get(walker.enemy()));
    }

    @Test
    void bothBlocksOfATallWallContributeToTheEstimateButOnlyTheFirstIsHit() {
        var tall = new Route(List.of(), List.of(gate, wall), 5);
        var options = new Route.Options(walker, List.of(tall, around), Map.of(), cell -> false);
        assertEquals(around, siege.routes(20, List.of(options), world).get(walker.enemy()));
        terrain.put(wall, new Breach.Block("test:glass", 6));
        var result = siege.routes(40, List.of(options), world).get(walker.enemy());
        assertEquals(tall, result);
        assertTrue(siege.breach(40, List.of(result.blow(walker.enemy()).orElseThrow()), world));
        assertEquals(List.of(gate), damaged);
    }

    @Test
    void compareTheDetourWithTheFastestBreachRegardlessOfOrder() {
        terrain.put(gate, new Breach.Block("test:gate", 20));
        terrain.put(wall, new Breach.Block("test:wall", 20));
        var slower = new Route(List.of(), List.of(wall), 7.00000000075);
        var faster = new Route(List.of(), List.of(gate), 7);
        var detour = new Route(List.of(corner), List.of(), 11.0000000015);
        for (var order : List.of(List.of(slower, faster, detour), List.of(faster, slower, detour),
                List.of(detour, slower, faster), List.of(detour, faster, slower),
                List.of(faster, detour, slower), List.of(slower, detour, faster))) {
            var choices = new Route.Options(walker, order, Map.of(), cell -> false);
            assertEquals(faster, siege.routes(20, List.of(choices), world).get(walker.enemy()));
        }
    }

    @Test
    void roundoffCannotMakeAnExactlyEqualBreachFasterThanWalking() {
        terrain.put(gate, new Breach.Block("test:gate", 12));
        var through = new Route(List.of(), List.of(gate), 14 / 5.0);
        var bypass = new Route(List.of(corner), List.of(), 26 / 5.0);
        for (var paths : List.of(List.of(through, bypass), List.of(bypass, through))) {
            var choices = new Route.Options(walker, paths, Map.of(), cell -> false);
            assertEquals(bypass, siege.routes(20, List.of(choices), world).get(walker.enemy()));
        }
    }

    @Test
    void tiesPreferMovementWithoutDestructionEvenForAnEnemyThatAlreadyStarted() {
        var bypass = new Route(List.of(corner), List.of(), 10);
        var options = new Route.Options(walker, List.of(gates, bypass), Map.of(), cell -> false);
        assertTrue(siege.breach(20, List.of(new Breach.Blow(walker.enemy(), gate)), world));
        assertEquals(bypass, siege.routes(40, List.of(options), world).get(walker.enemy()));
        assertTrue(siege.pauseIfNeeded(List.of()));
        assertTrue(siege.routes(40, List.of(options), world).isEmpty());
    }
}
