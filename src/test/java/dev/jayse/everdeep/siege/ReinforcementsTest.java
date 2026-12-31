package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.TestWaves.onFlatGround;
import static dev.jayse.everdeep.siege.TestWaves.dryGround;
import static org.junit.jupiter.api.Assertions.*;

class ReinforcementsTest {
    private final Cell core = new Cell(-4, 70, 0);
    private final List<Participant.Notice> notices = new ArrayList<>();
    private final List<Participant> solo = List.of(
            new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, notices::add));
    private final UUID ordinary = new UUID(3, 1);
    private final List<Wave.Group> arrivals = new ArrayList<>();
    private final List<UUID> enemies = new ArrayList<>();
    private Runnable onCheck = () -> {};

    private Siege battle(int number) {
        var index = new AtomicInteger();
        var planner = onFlatGround(n -> index.getAndIncrement() % n);
        return battle(number, planner);
    }

    private Siege battle(int number, Wave.Planner planner) {
        var wave = Wave.announce(number, 1, core, planner);
        var siege = new Siege(planner, Siege.View.preparation(core, 1000, wave));
        siege.onJoin(solo.getFirst());
        assertEquals(wave, notices.getLast().view().wave());
        assertEquals(wave.count(), notices.getLast().view().remaining());
        assertFalse(siege.deploy(group -> fail()));
        assertTrue(siege.advance(wave.preparationTicks(), solo));
        assertEquals(Siege.Stage.BATTLE, notices.getLast().view().stage());
        return siege;
    }

    private UUID enter(Wave.Group group) {
        arrivals.add(group);
        var id = new UUID(2, arrivals.size());
        enemies.add(id);
        return id;
    }

    @ParameterizedTest
    @CsvSource({"1,8,8", "47,100,100", "48,102,100", "55,113,100", "60,119,100"})
    void firstModelFillsTheFieldCountingTheMandatoryLeader(int number, int announced, int firstGroup) {
        var siege = battle(number);
        assertEquals(announced, notices.getLast().view().remaining());
        assertTrue(siege.deploy(this::enter));
        assertEquals(firstGroup, enemies.size());
        assertEquals(firstGroup, siege.view().orElseThrow().enemies().size());
        assertEquals(announced, siege.view().orElseThrow().remaining());
        assertFalse(siege.deploy(group -> fail()));
        assertFalse(siege.enemyDied(ordinary, solo));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(solo));
        assertEquals(number == 60 ? Wave.Rank.BOSS : number == 55 ? Wave.Rank.MINI_BOSS : Wave.Rank.REGULAR,
                arrivals.getFirst().rank());
        assertTrue(arrivals.stream().skip(1).allMatch(g -> g.rank() == Wave.Rank.REGULAR));
    }

    @ParameterizedTest
    @ValueSource(ints = {47, 48})
    void eachDeathReleasesOnePlaceUntilTheReserveIsEmpty(int number) {
        var siege = battle(number);
        var wave = siege.view().orElseThrow().wave();
        assertTrue(siege.deploy(this::enter));
        assertFalse(siege.enemyDied(ordinary, solo));
        int initial = arrivals.size();
        for (int deaths = 1; deaths <= wave.count(); deaths++) {
            var id = enemies.get(deaths - 1);
            assertTrue(siege.enemyDied(id, solo));
            assertFalse(siege.enemyDied(id, solo));
            int left = wave.count() - deaths;
            if (left == 0) break;
            assertEquals(left, notices.getLast().view().remaining());
            assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(solo));
            int before = arrivals.size();
            boolean hasMore = before < wave.count();
            assertEquals(hasMore, siege.deploy(this::enter));
            assertEquals(before + (hasMore ? 1 : 0), arrivals.size());
            assertEquals(Math.min(initial, left), siege.view().orElseThrow().enemies().size());
            assertEquals(left, siege.view().orElseThrow().remaining());
            assertEquals(Siege.Stage.BATTLE, siege.view().orElseThrow().stage());
        }
        assertEquals(wave.groups().stream().flatMap(g -> Collections.nCopies(g.count(), g).stream()).toList(), arrivals);
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(solo));
        assertEquals(Siege.Stage.REWARD, notices.getLast().view().stage());
        assertEquals(0, notices.getLast().view().remaining());
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(solo));
    }

    @Test
    void twoDeathsBeforeDeploymentAdmitBothReplacementsOnTheSameTick() {
        var siege = battle(48);
        assertTrue(siege.deploy(this::enter));
        assertTrue(siege.enemyDied(enemies.get(0), solo));
        assertTrue(siege.enemyDied(enemies.get(1), solo));
        assertFalse(siege.deploy(group -> null));
        assertFalse(siege.deploy(group -> enemies.getLast()));
        assertEquals(98, siege.view().orElseThrow().enemies().size());
        assertTrue(siege.deploy(this::enter));
        assertEquals(102, arrivals.size());
        assertEquals(100, siege.view().orElseThrow().enemies().size());
        assertEquals(100, siege.view().orElseThrow().remaining());
        assertFalse(siege.deploy(group -> fail()));
    }

    @Test
    void loadingTheApproachCannotOpenTheSamePortalTwice() {
        var planner = dryGround(n -> 0, p -> p, (x, z) -> {
            onCheck.run();
            return true;
        });
        var siege = battle(48, planner);
        onCheck = () -> {
            onCheck = () -> {};
            siege.deploy(this::enter);
        };
        assertTrue(siege.deploy(this::enter));
        assertEquals(100, arrivals.size());
        assertEquals(100, siege.view().orElseThrow().enemies().size());
    }

    @Test
    void aPauseDuringTheGroundCheckKeepsTheNextEnemyInReserve() {
        var planner = dryGround(n -> 0, p -> {
            onCheck.run();
            return p;
        }, (x, z) -> true);
        var siege = battle(48, planner);
        onCheck = () -> siege.pauseIfNeeded(List.of());
        assertFalse(siege.deploy(this::enter));
        assertEquals(0, arrivals.size());
        assertTrue(siege.paused());
        assertEquals(102, siege.view().orElseThrow().remaining());
    }

    @Test
    void thePortalCannotAdmitAnotherGroupWhileFillingItsLastFreePlace() {
        var siege = battle(48);
        assertTrue(siege.deploy(this::enter));
        assertTrue(siege.enemyDied(enemies.getFirst(), solo));
        assertTrue(siege.deploy(group -> {
            assertFalse(siege.deploy(this::enter));
            return enter(group);
        }));
        assertEquals(101, arrivals.size());
        assertEquals(100, siege.view().orElseThrow().enemies().size());
    }

    @Test
    void aPauseAtThePortalStopsTheRemainingArrivals() {
        var siege = battle(48);
        assertTrue(siege.deploy(feet -> siege.pauseIfNeeded(List.of()), (group, feet) -> enter(group)));
        assertEquals(1, arrivals.size());
        assertTrue(siege.paused());
        assertFalse(siege.deploy(group -> fail()));
        assertTrue(siege.resume(solo.getFirst().id(), siege.battleId(), solo));
        assertTrue(siege.deploy(this::enter));
        assertEquals(100, arrivals.size());
        assertEquals(102, siege.view().orElseThrow().remaining());
    }

    @Test
    void aDeathDuringAnArrivalCannotRestoreAnAlreadyDefeatedEnemy() {
        var siege = battle(48);
        assertTrue(siege.deploy(this::enter));
        assertTrue(siege.enemyDied(enemies.getFirst(), solo));
        var other = enemies.get(1);
        assertTrue(siege.deploy(group -> {
            assertTrue(siege.enemyDied(other, solo));
            return enter(group);
        }));
        var view = siege.view().orElseThrow();
        assertFalse(view.enemies().contains(other));
        assertEquals(notices.getLast().view().remaining(), view.remaining());
        assertEquals(view.wave().count() - 2, view.remaining());
        assertEquals(99, view.enemies().size());
        assertTrue(siege.deploy(this::enter));
        assertEquals(100, siege.view().orElseThrow().enemies().size());
    }
}
