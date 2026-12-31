package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.MiningRings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArtifactPickaxeProgressTest {
    private float obsidian(int percent) {
        return new MiningRings.Bonus(percent).speed(8f) / 50 / 30;
    }

    @Test
    void firstModelExpiringAfter95TicksStillLetsTheOwnerFinishOnTick117() {
        var swing = new PickaxeProgress(obsidian(75), 75);
        float client = 0;
        int stop = 0;
        for (int tick = 1; tick <= 188; tick++) {
            int percent = tick <= 95 ? 75 : 0;
            float rate = obsidian(percent);
            client += rate;
            float progress = swing.rate(tick, rate, percent) * (tick + 1);
            if (client < 1) continue;
            stop = tick;
            assertTrue(progress >= .7f, "server would delay STOP with " + progress);
            assertEquals(client + obsidian(75), progress, 1e-5);
            assertEquals(progress, swing.rate(tick, rate, percent) * (tick + 1));
            break;
        }
        assertEquals(117, stop);
    }

    @Test
    void midBlockChangesAffectOnlyLaterTicksIncludingTheDelayedFinish() {
        var swing = new PickaxeProgress(.1f, 0);
        assertEquals(.1f, swing.rate(1, .1f, 0));
        assertEquals(.4f, swing.rate(2, .2f, 100) * 3, 1e-6);
        assertEquals(.4f, swing.rate(2, .2f, 100) * 3, 1e-6);
        assertEquals(.6f, swing.rate(3, .2f, 100) * 4, 1e-6);
        assertEquals(.9f, swing.rate(6, .1f, 0) * 7, 1e-6);
        assertEquals(1f, swing.rate(7, .1f, 0) * 8, 1e-6);
    }

    @Test
    void anUnchangedBonusLeavesVanillaSpeedAndASeparateSwingUntouched() {
        var first = new PickaxeProgress(.02f, 15);
        var separate = new PickaxeProgress(.01f, 0);
        assertEquals(.04f, first.rate(1, .04f, 15));
        first.rate(2, .01f, 0);
        assertEquals(.2f, separate.rate(1, .2f, 0));
        assertEquals(.3f, separate.rate(2, .3f, 0));
    }
}
