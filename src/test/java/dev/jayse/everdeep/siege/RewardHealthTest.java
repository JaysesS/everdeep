package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RewardHealthTest {
    private final WaveRewards rewards = new WaveRewards(Map.of(Bonus.HEART, 1), Bonus.HEART, Map.of());

    @Test
    void leavingTheEndRestoresTheBonusWithoutHealingOrClampingToTheOldMaximum() {
        for (double startingHealth : new double[]{20, 19, 7.5}) {
            var awarded = rewards.applyHearts(startingHealth, 0, 0, true).orElseThrow();
            assertTrue(awarded.extra() > 0);
            var clone = rewards.applyHearts(awarded.health(), awarded.extra(), 0, true).orElseThrow();
            assertEquals(awarded, clone);
            assertTrue(rewards.applyHearts(clone.health(), clone.extra(), clone.extra(), true).isEmpty());
            assertEquals(startingHealth, clone.health() - clone.extra());
        }
    }

    @Test
    void aHeartAwardedDuringCreditsPreservesTheWoundOnReturn() {
        var absent = rewards.applyHearts(19, 0, 0, false).orElse(new WaveRewards.Health(19, 0));
        var returned = rewards.applyHearts(absent.health(), absent.extra(), 0, true).orElseThrow();
        assertEquals(19 + rewards.extraHealth(), returned.health());
        assertEquals(rewards.extraHealth(), returned.extra());
        assertTrue(rewards.applyHearts(0, 0, 0, false).isEmpty());
    }
}
