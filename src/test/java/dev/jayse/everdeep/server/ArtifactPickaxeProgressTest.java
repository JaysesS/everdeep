package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.MiningRings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @Test
    void switchingBetweenEquivalentPicksKeepsTheWorkAlreadyDone() {
        record Pick(String kind, int wear) {}
        var original = new Pick("diamond", 14);
        var hand = new Pick[]{original};
        var swing = new PickaxeProgress(obsidian(75), 75, () -> !original.kind().equals(hand[0].kind()));
        float rate = 0;
        for (int tick = 1; tick <= 117; tick++) {
            if (tick == 100) hand[0] = new Pick("diamond", 0);
            int bonus = tick <= 95 ? 75 : 0;
            rate = swing.rate(tick, obsidian(bonus), bonus);
        }
        assertEquals(1.013333f, rate * 118, 1e-5);
        hand[0] = new Pick("iron", 0);
        assertEquals(.001f, swing.rate(118, .001f, 0));
    }

    @Test
    void whileAnotherBlockIsFinishingTheCurrentOneStillUsesEachTicksBonus() {
        var previous = new PickaxeProgress(.005f, 75);
        var current = new PickaxeProgress(.07f, 75);
        for (int i = 1; i <= 15; i++) {
            int bonus = i <= 14 ? 75 : 0;
            assertTrue(previous.rate(46 + i, .005f, bonus) * (47 + i) < 1);
            int tick = i;
            PickaxeProgress.beforeTick(true, true, () -> {},
                    () -> current.whileDelayed(tick, () -> bonus == 0 ? .04f : .07f, () -> bonus));
        }
        assertEquals(1.09f, current.rate(15, .04f, 0) * 16, 1e-6);
    }

    @Test
    void aLateBonusDuringDelayedWorkCannotRetroactivelyQualifyAnEarlyStop() {
        var swing = new PickaxeProgress(6f / 45, 0);
        for (int tick = 1; tick <= 3; tick++) swing.whileDelayed(tick, () -> 6f / 45, () -> 0);
        assertEquals(30.9f / 45, swing.rate(4, 6.9f / 45, 15) * 5, 1e-6);
    }

    @ParameterizedTest
    @CsvSource({"3, 4, 5, 6", "3, 4, 6, 7", "50, 15, 16, 32"})
    void firstModelReturningToTheEnchantedPickaxeCannotReviveAnInterruptedHit(
            int hardness, int stop, int change, int back) {
        int[] efficiency = {26};
        var swing = new PickaxeProgress(34 * 1.75f / hardness / 30, 75, () -> efficiency[0] != 26);
        for (int tick = 1; tick <= back; tick++) {
            efficiency[0] = tick < change || tick == back ? 26 : 0;
            int percent = tick < change ? 75 : 0;
            boolean airborne = hardness == 3 && tick >= 2;
            float speed = (8f + efficiency[0]) / (airborne ? 5 : 1);
            float rate = new MiningRings.Bonus(percent).speed(speed) / hardness / 30;
            float progress = swing.rate(tick, rate, percent) * (tick + 1);
            if (tick == stop) assertTrue(progress < .7f);
            if (tick >= stop) assertTrue(progress < 1f, "premature break at " + progress);
            if (tick == back) assertEquals(rate * (tick + 1), progress);
        }
    }

    @Test
    void aCurrentHitInterruptedWhileAnotherBlockFinishesAlsoStaysInterrupted() {
        boolean[] changed = {true};
        var swing = new PickaxeProgress(.2f, 50, () -> changed[0]);
        swing.whileDelayed(1, () -> .02f, () -> 0);
        changed[0] = false;
        swing.whileDelayed(2, () -> .1f, () -> 0);
        assertEquals(.1f, swing.rate(3, .1f, 0));
    }
}
