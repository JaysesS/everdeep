package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class JetpackTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final Participant player = new Participant(new UUID(46, 1), MINING, true, false, notice -> {});

    @ParameterizedTest
    @CsvSource({"COMMON,4,16", "UNCOMMON,5,25", "RARE,6,36", "EPIC,7,49", "LEGENDARY,8,64"})
    void scenario47FirstModelOneFullChargeOfUnobstructedAscent(GearRarity rarity, int seconds, int height) {
        var pack = new Jetpack(rarity, 0);
        assertEquals(seconds * 20, pack.remaining());
        double y = 0;
        for (int tick = 1; tick <= seconds * 20; tick++) {
            var step = siege.thrust(player, pack, true, true).orElseThrow();
            y += step.rise();
            assertEquals(seconds / 20.0, step.rise());
            pack = step.pack();
            assertEquals(seconds * 20 - tick, pack.remaining());
        }
        assertEquals(height, y, 1e-9);
        assertTrue(siege.thrust(player, pack, true, true).isEmpty());
    }

    @Test
    void scenario46StoppingOrTakingOffThePackLeavesItsRemainingTimeForTheNextBurst() {
        var pack = new Jetpack(GearRarity.COMMON, 78);
        assertTrue(siege.thrust(player, pack, true, false).isEmpty(), "Ordinary jump on the ground");
        var first = siege.thrust(player, pack, true, true).orElseThrow();
        assertEquals(1, first.pack().remaining());
        assertTrue(siege.thrust(player, first.pack(), false, true).isEmpty());
        assertTrue(siege.thrust(player, null, true, true).isEmpty(), "No pack in the chest slot");
        var last = siege.thrust(player, first.pack(), true, true).orElseThrow();
        assertEquals(0, last.pack().remaining());
        assertTrue(siege.thrust(player, last.pack(), true, true).isEmpty());
    }

    @Test
    void spectatorDeadOrReturningMinersCantFlyAndPauseDoesNotSpendCharge() {
        var pack = new Jetpack(GearRarity.RARE, 0);
        for (var blocked : List.of(
                new Participant(player.id(), MINING, false, false, notice -> {}),
                new Participant(player.id(), MINING, true, true, notice -> {}),
                new Participant(player.id(), MINING, true, false, true, notice -> {}, () -> {}))) {
            assertTrue(siege.thrust(blocked, pack, true, true).isEmpty());
        }
        var core = new Cell(0, 68, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var active = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        assertTrue(active.pauseIfNeeded(List.of()));
        assertTrue(active.thrust(player, pack, true, true).isEmpty());
        assertTrue(active.resume(player.id(), active.battleId(), List.of(player)));
        assertEquals(119, active.thrust(player, pack, true, true).orElseThrow().pack().remaining());
    }
}
