package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class CoreAttackTest {
    private final Cell center = new Cell(0, 64, 0);
    private final Cell edge = new Cell(1, 64, 0);
    private final Cell corner = new Cell(1, 64, 1);
    private final UUID zombie = new UUID(1, 1);
    private final UUID second = new UUID(1, 2);
    private final UUID ordinary = new UUID(2, 1);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(3, 1), Siege.Dimension.OVERWORLD, true, false, left::add),
            new Participant(new UUID(3, 2), Siege.Dimension.OVERWORLD, true, false, right::add));

    private Siege battle(double health) {
        var wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 2, Wave.From.NORTH)));
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, health, wave));
        siege.advance(wave.preparationTicks(), team);
        var ids = List.of(zombie, second).iterator();
        siege.deploy(group -> ids.next());
        return siege;
    }

    private CoreAttack attack(UUID id) {
        return new CoreAttack(id, 2 + CoreAttack.REACH - 0.25, 65.5, 0.75, part -> true);
    }

    @Test
    void oneStrikeAcrossTwoPartsReachesOnlyTheNearestAndBothPlayersSeeOneLoss() {
        var siege = battle(1000);
        var hit = attack(zombie);
        var landed = siege.strikeCore(20, List.of(hit, hit, attack(ordinary)), team);
        assertEquals(Map.of(zombie, edge), landed);
        double after = siege.view().orElseThrow().health();
        assertTrue(after < 1000);
        assertEquals(after, left.getLast().view().health());
        assertEquals(2, left.size());
        assertEquals(left, right);
        siege = new Siege(ZOMBIES, siege.view().orElseThrow());
        assertTrue(siege.strikeCore(20, List.of(hit), team).isEmpty());
        assertEquals(after, siege.view().orElseThrow().health());
        assertFalse(siege.strikeCore(20 + CoreAttack.INTERVAL, List.of(hit), team).isEmpty());
        assertEquals(after - (1000 - after), siege.view().orElseThrow().health());
    }

    @Test
    void anObstacleCanBlockOnePartOrTheEntireCoreAndVerticalDistanceCounts() {
        var siege = battle(1000);
        var obscured = new CoreAttack(zombie, 2 + CoreAttack.REACH - 0.25, 65.5, 0.75, part -> !part.equals(edge));
        var occluded = new CoreAttack(second, 2.5, 65.5, 0.75, part -> false);
        var elevated = new CoreAttack(second, 0.5, 65 + CoreAttack.REACH + 0.25, 0.5, part -> true);
        assertEquals(Map.of(zombie, corner), siege.strikeCore(20, List.of(obscured, occluded, elevated), team));
        siege.enemyDied(zombie, team);
        assertTrue(siege.strikeCore(40, List.of(attack(zombie), attack(ordinary)), team).isEmpty());
    }

    @Test
    void neitherAnOrdinaryMobNorAnExplosionOutsideBattleDamagesTheCore() {
        var siege = new Siege(ZOMBIES, Siege.View.preparation(center, 950, Wave.announce(1, 2, center, ZOMBIES)));
        assertTrue(siege.strikeCore(20, List.of(attack(ordinary)), team).isEmpty());
        var restored = new ArrayList<Cell>();
        siege.onBlockReplaced(corner, restored::add);
        assertEquals(List.of(corner), restored);
        assertEquals(950, siege.view().orElseThrow().health());
        assertTrue(left.isEmpty());
        assertTrue(right.isEmpty());
    }

    @Test
    void firstModelAddsConcurrentStrikesAndPreservesFractionalHealthUntilZero() {
        var siege = battle(10.5);
        var tooHigh = new CoreAttack(zombie, 0.5, 67.01, 0.5, part -> true);
        assertTrue(siege.strikeCore(20, List.of(tooHigh), team).isEmpty());
        siege.strikeCore(20, List.of(attack(zombie), attack(second)), team);
        assertEquals(0.5, siege.view().orElseThrow().health());
        assertEquals(0.5, left.getLast().view().health());
        siege.strikeCore(40, List.of(attack(zombie), attack(second)), team);
        assertEquals(0, siege.view().orElseThrow().health());
        assertTrue(siege.strikeCore(60, List.of(attack(zombie)), team).isEmpty());
        assertEquals(left, right);
    }

    @Test
    void everyPartFromAboveSharesTheSamePoolAtTheReachBoundary() {
        var siege = battle(1000);
        double lastHealth = 1000;
        int tick = 0;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                var hit = new CoreAttack(zombie, x + 0.5, 65 + CoreAttack.REACH, z + 0.5, part -> true);
                assertEquals(Map.of(zombie, new Cell(x, 64, z)), siege.strikeCore(tick, List.of(hit), team));
                double remaining = siege.view().orElseThrow().health();
                assertTrue(remaining < lastHealth);
                assertEquals(remaining, right.getLast().view().health());
                assertEquals(left, right);
                lastHealth = remaining;
                tick += CoreAttack.INTERVAL;
            }
        }
    }

    @Test
    void aDefenderOnAnExpeditionReceivesTheSameHitFromTheOverworld() {
        var siege = battle(1000);
        var travelling = new Participant(team.getLast().id(), Siege.Dimension.MINING, true, false, right::add);
        var online = List.of(team.getFirst(), travelling);
        assertEquals(Map.of(zombie, edge), siege.strikeCore(20, List.of(attack(zombie)), online));
        assertEquals(siege.view().orElseThrow(), right.getLast().view());
        assertEquals(left, right);
    }

    @Test
    void aVillagerOrGolemCannotShieldAnExposedPartByBeingTheVanillaTarget() {
        var siege = battle(1000);
        var diverted = new CoreAttack(zombie, team.getFirst().id(), 2.5, 65.5, 0.5, part -> true);
        var distracted = new CoreAttack(zombie, ordinary, 2.5, 65.5, 0.5, part -> true);
        assertTrue(siege.strikeCore(20, List.of(diverted), team).isEmpty());
        assertEquals(1000, siege.view().orElseThrow().health());
        assertEquals(Map.of(zombie, edge), siege.strikeCore(20, List.of(distracted), team));
        assertEquals(siege.view().orElseThrow(), left.getLast().view());
        assertEquals(left, right);
    }
}
