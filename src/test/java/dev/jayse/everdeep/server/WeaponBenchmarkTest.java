package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.GearRarity;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.server.GateRange.Conditions.*;
import static dev.jayse.everdeep.server.GateRange.Lane.*;
import static dev.jayse.everdeep.siege.GearRarity.LEGENDARY;
import static org.junit.jupiter.api.Assertions.*;

class WeaponBenchmarkTest {
    @ParameterizedTest
    @CsvSource({"10,31", "20,61", "30,91", "40,121"})
    void scenario32SeparateTargetsAndTheBossStillOccupiesOnePlace(int wave, int zombies) {
        for (int density : new int[]{1, 3}) {
            var trial = new GateRange(wave, density, LEGENDARY, ARROWS, STONES);
            assertEquals(zombies, trial.zombies());
            var result = trial.fight(EXAMPLE);
            assertEquals(40, result.arrows());
            assertEquals(20, result.stones());
            assertEquals(13 + 5 * density, result.kills());
            assertEquals(267 + 100 * density, result.healthLost(), .001);
            assertEquals(33, result.firstDeath());
            assertEquals(zombies - result.kills(), result.survivors());
            assertEquals(Math.min(99, result.survivors()), result.active());
        }
    }

    @ParameterizedTest
    @CsvSource({"COMMON,20,10,12,284", "UNCOMMON,24,12,17,340", "RARE,30,15,19,425",
            "EPIC,36,18,24,510", "LEGENDARY,40,20,28,567"})
    void everyRarityInTheThirtySecondExample(GearRarity rarity, int arrows, int stones, int kills, int damage) {
        var result = new GateRange(40, 3, rarity, ARROWS, STONES).fight(EXAMPLE);
        assertEquals(arrows, result.arrows());
        assertEquals(stones, result.stones());
        assertEquals(kills, result.kills());
        assertEquals(damage, result.healthLost(), .001);
        assertEquals(0, result.misses());
    }

    @ParameterizedTest
    @CsvSource({"1,11,237.712", "3,14,286.58"})
    void firstModelDamageAgainstArmoredZombiesWithoutMisses(int density, int playerKills, double lost) {
        var player = new GateRange(40, density, LEGENDARY, SWORD).fight(ARMORED);
        var launcher = new GateRange(40, density, LEGENDARY, STONES).fight(ARMORED);
        var pair = new GateRange(40, density, LEGENDARY, ARROWS, STONES).fight(ARMORED);
        check(player, 0, 0, 0, 39, playerKills, lost);
        check(launcher, 0, 20, 0, 126, 4 * density, 80 * density);
        check(pair, 40, 20, 0, 48, 10 + 4 * density, 200 + 80 * density);
    }

    @ParameterizedTest
    @CsvSource({"10,1", "10,3", "20,1", "20,3", "30,1", "30,3", "40,1", "40,3"})
    void scenario32SameZombiesWithArmorAndEveryFifthAttackMissing(int wave, int density) {
        var player = new GateRange(wave, density, LEGENDARY, SWORD).fight(ARMORED_WITH_MISSES);
        var turret = new GateRange(wave, density, LEGENDARY, ARROWS).fight(ARMORED_WITH_MISSES);
        var launcher = new GateRange(wave, density, LEGENDARY, STONES).fight(ARMORED_WITH_MISSES);
        var pair = new GateRange(wave, density, LEGENDARY, ARROWS, STONES).fight(ARMORED_WITH_MISSES);

        check(player, 0, 0, 9, 39, density == 1 ? 9 : 11, density == 1 ? 191.808 : 232.484);
        check(turret, 40, 0, 8, 48, 8, 160);
        check(launcher, 0, 20, 4, 156, 3 * density, 64.92 * density);
        check(pair, 40, 20, 12, 48, 8 + 3 * density, 160 + 64.92 * density);
        assertEquals(density == 1 ? 10 : 12, player.targets());
        assertEquals(8, turret.targets());
        assertEquals(4 * density, launcher.targets());
        assertEquals(turret.targets() + launcher.targets(), pair.targets());
    }

    private static void check(GateRange.Result result, int arrows, int stones, int misses, int firstDeath,
                              int killed, double healthLost) {
        assertEquals(arrows, result.arrows());
        assertEquals(stones, result.stones());
        assertEquals(misses, result.misses());
        assertEquals(firstDeath, result.firstDeath());
        assertEquals(killed, result.kills());
        assertEquals(healthLost, result.healthLost(), .001);
    }

    @ParameterizedTest
    @CsvSource({"COMMON,20,10,7,184.28", "UNCOMMON,24,12,11,220", "RARE,30,15,12,269.52",
            "EPIC,36,18,16,325.904", "LEGENDARY,40,20,17,354.76"})
    void firstModelDamageByRarityWithArmorAndMisses(GearRarity rarity, int arrows, int stones, int kills, double lost) {
        var pair = new GateRange(40, 3, rarity, ARROWS, STONES).fight(ARMORED_WITH_MISSES);
        assertEquals(arrows, pair.arrows());
        assertEquals(stones, pair.stones());
        assertEquals(kills, pair.kills());
        assertEquals(lost, pair.healthLost(), .001);
        assertEquals(arrows / 5 + stones / 5, pair.misses());
    }

    @ParameterizedTest
    @CsvSource({"1,20,416.728", "3,28,587.244"})
    void independentGatesShareTheReserveAndNeverCountOneZombieTwice(int density, int killed, double lost) {
        var team = new GateRange(40, density, LEGENDARY, SWORD, ARROWS, STONES).fight(ARMORED_WITH_MISSES);
        check(team, 40, 20, 21, 39, killed, lost);
        assertEquals(121 - killed, team.survivors());
        assertEquals(Math.min(99, team.survivors()), team.active());
    }
}
