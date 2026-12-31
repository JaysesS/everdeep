package dev.jayse.everdeep.siege;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.TestBags.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactMiningTest {
    private final Player player = new Player();
    private final UUID id = new UUID(35, 1);
    private final Participant miner = new Participant(id, Siege.Dimension.OVERWORLD, true, false, notice -> {});
    private final Cell core = new Cell(1, 64, 3);
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 1, core, ZOMBIES)));

    private void wear(GearRarity rarity) {
        var minerRing = new Stack("miner_ring");
        var prospector = new Stack("prospector_ring");
        minerRing.rarity = prospector.rarity = rarity;
        player.inventory.put(12, minerRing);
        player.inventory.put(0, new Stack("backpack"));
        player.open(0);
        player.put(17, prospector, Bag.Cargo.ARTIFACT);
    }

    private int bonus() {
        return siege.mining(id, Siege.artifacts(player)).percent();
    }

    private void mined(int blocks) {
        siege.mined(id, Siege.artifacts(player), blocks);
    }

    @ParameterizedTest
    @CsvSource({"COMMON,10,15", "UNCOMMON,20,30", "RARE,30,45", "EPIC,40,60", "LEGENDARY,50,75"})
    void firstModelChecksEachStepAndTheCapForEachRarity(GearRarity rarity, int fixed, int peak) {
        wear(rarity);
        assertEquals(fixed, bonus());
        for (int step = 1; step <= 6; step++) {
            mined(9);
            assertEquals(fixed + peak * Math.min(step, 5) / 5, bonus());
        }
        player.inventory.remove(12);
        assertEquals(peak, bonus());
        siege.advanceMining(99);
        assertEquals(peak, bonus());
        siege.advanceMining(1);
        assertEquals(0, bonus());
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void onlyTheOwnersActualHarvestAdvancesAndRenewsTheSeries(GearRarity rarity) {
        wear(rarity);
        int fixed = bonus();
        assertTrue(fixed > 0);
        mined(0);
        assertEquals(fixed, bonus());
        mined(1);
        int step = bonus() - fixed;
        assertTrue(step > 0);
        assertEquals(fixed, siege.mining(new UUID(35, 2), Siege.artifacts(player)).percent());
        siege.advanceMining(80);
        mined(9);
        assertEquals(fixed + 2 * step, bonus());
        siege.advanceMining(80);
        mined(0);
        assertEquals(fixed + 2 * step, bonus());
        siege.advanceMining(20);
        assertEquals(fixed, bonus());
        mined(3);
        assertEquals(fixed + step, bonus());
    }

    @Test
    void scenario35MovingBetweenBagsChangingWorldAndPausingKeepTheSeriesUntilRemovalOrLogout() {
        wear(GearRarity.RARE);
        int fixed = bonus();
        mined(9);
        int current = bonus();
        assertTrue(current > fixed);
        var ring = player.slots.get(17);
        player.put(17, EMPTY);
        player.inventory.put(41, ring);
        assertEquals(current, bonus());
        player.inventory.put(40, new Stack("miners_bag"));
        player.open(40);
        player.inventory.remove(41);
        player.put(8, ring, Bag.Cargo.ARTIFACT);
        var away = new Participant(id, Siege.Dimension.MINING, true, false, notice -> {});
        siege.onJoin(away);
        assertEquals(current, bonus());
        siege.advanceMining(77);
        assertTrue(siege.pauseIfNeeded(List.of()));
        siege.advanceMining(200);
        mined(9);
        assertEquals(current, bonus());
        assertTrue(siege.resume(id, siege.battleId(), List.of(away)));
        siege.advanceMining(22);
        assertEquals(current, bonus());
        siege.advanceMining(1);
        assertEquals(fixed, bonus());
        mined(1);
        player.put(8, EMPTY);
        assertEquals(fixed, bonus());
        player.put(8, ring, Bag.Cargo.ARTIFACT);
        assertEquals(fixed, bonus());
        mined(1);
        assertEquals(current, bonus());
        siege.disconnected(away, List.of());
        siege.onJoin(miner);
        assertEquals(fixed, bonus());
    }

    @Test
    void firstModelScenario35FiveEnchantedPassesThenFiveSecondsWithoutMining() {
        wear(GearRarity.RARE);
        var drill = new HandDrill(GearRarity.RARE, 0);
        var center = new Cell(15, 23, 12);
        var square = new java.util.HashSet<Cell>();
        var world = new HandDrill.World() {
            @Override public HandDrill.Rock rock(Cell cell) {
                return square.contains(cell) ? new HandDrill.Rock("obsidian", HandDrill.Level.DIAMOND,
                        50f, false, false, false) : null;
            }

            @Override public float speed(Cell cell) {
                float enchanted = 6 * drill.speedMultiplier() + 5; // Efficiency II
                return siege.mining(id, Siege.artifacts(player)).speed(enchanted);
            }
            @Override public boolean mine(Cell cell) { return square.remove(cell); }
            @Override public int applyWear() { return 1; }
        };
        for (int percent : List.of(30, 39, 48, 57, 66, 75)) {
            assertEquals(percent, bonus());
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) square.add(center.offset(x, 0, z));
            }
            var pass = siege.drill(miner, drill, center, HandDrill.Axis.Y, world).orElseThrow();
            assertEquals((int) Math.ceil(1500 / (14 * (1 + percent / 100.0))), pass.ticks());
            assertFalse(pass.advance(pass.ticks() - 1, world));
            siege.advanceMining(pass.ticks());
            assertEquals(percent, bonus());
            if (percent == 75) square.clear();
            if (percent == 48) square.remove(center);
            assertTrue(pass.advance(1, world));
            assertEquals(percent == 75 ? 0 : percent == 48 ? 8 : 9, pass.mined());
            mined(pass.mined());
            assertTrue(square.isEmpty());
            if (percent == 75) {
                siege.advanceMining(99 - pass.ticks());
                assertEquals(75, bonus());
            }
        }
        siege.advanceMining(1);
        assertEquals(30, bonus());
    }

    @Test
    void firstModelLegendaryRingsApplyOnceAndSuccessfulMiningAtTheCapRenewsIt() {
        wear(GearRarity.LEGENDARY);
        for (int i = 0; i < 5; i++) mined(1);
        siege.advanceMining(99);
        mined(1);
        siege.advanceMining(99);
        var peak = siege.mining(id, Siege.artifacts(player));
        assertEquals(125, peak.percent());
        assertEquals(2.25f * (8 + 5), peak.speed(8 + 5));
        assertEquals(2.25f * (12 + 5), peak.speed(12 + 5));
        siege.advanceMining(1);
        assertEquals(50, bonus());
    }

    @Test
    void removingOnlyThePermanentRingKeepsTheSeriesUntilTheProspectorRingIsRemoved() {
        wear(GearRarity.EPIC);
        int permanent = bonus();
        mined(1);
        int step = bonus() - permanent;
        var ring = player.inventory.remove(12);
        assertEquals(step, bonus());
        player.inventory.put(12, ring);
        assertEquals(permanent + step, bonus());
        var bag = player.inventory.remove(0);
        assertEquals(permanent, bonus());
        mined(9);
        player.inventory.put(0, bag);
        assertEquals(permanent, bonus());
    }

    @Test
    void swappingForAnotherRarityCannotTransferThePreviousRingsProgress() {
        wear(GearRarity.COMMON);
        int fixed = bonus();
        mined(1);
        assertTrue(bonus() > fixed);
        var replacement = new Stack("prospector_ring");
        replacement.rarity = GearRarity.LEGENDARY;
        player.put(17, replacement, Bag.Cargo.ARTIFACT);
        assertEquals(fixed, bonus());
        mined(9);
        int first = bonus();
        mined(9);
        assertTrue(bonus() > first);
        player.put(17, new Stack("prospector_ring"), Bag.Cargo.ARTIFACT);
        mined(1);
        int newStep = bonus() - fixed;
        player.put(17, EMPTY);
        assertEquals(fixed, bonus());
        player.put(17, new Stack("prospector_ring"), Bag.Cargo.ARTIFACT);
        mined(1);
        assertEquals(fixed + newStep, bonus());
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void eitherRarityContributesOnlyItsOwnShareToTheEnchantedTool(GearRarity permanent) {
        wear(permanent);
        int fixed = bonus();
        for (var series : GearRarity.values()) {
            player.put(17, EMPTY);
            assertEquals(fixed, bonus());
            var ring = new Stack("prospector_ring");
            ring.rarity = series;
            player.put(17, ring, Bag.Cargo.ARTIFACT);
            int maximum = Artifacts.Kind.PROSPECTOR_RING.bonus(series);
            for (int action = 1; action <= 6; action++) {
                mined(action);
                int extra = maximum * Math.min(action, 5) / 5;
                var result = siege.mining(id, Siege.artifacts(player));
                assertEquals(fixed + extra, result.percent());
                assertEquals((1700 + 17 * (fixed + extra)) / 100f, result.speed(17));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"EPIC,5", "LEGENDARY,4"})
    void firstModelAnExactFourTickPassDoesNotRoundUpToFive(GearRarity prospector, int actions) {
        wear(prospector);
        player.inventory.get(12).rarity = GearRarity.LEGENDARY;
        for (int i = 0; i < actions; i++) mined(9);
        var drill = new HandDrill(GearRarity.UNCOMMON, 0);
        assertEquals(110, bonus());
        assertPass(drill, 3.5f, 6 * drill.speedMultiplier() + 5, 26.25f, 4);
    }

    @ParameterizedTest
    @CsvSource({"UNCOMMON, UNCOMMON, 10, 3.5, 4.2, 25", "UNCOMMON, EPIC, 0, 3.5, 2.1, 50",
            "RARE, LEGENDARY, 0, 22.5, 2.7, 250"})
    void firstModelAirbornePassKeepsFractionalSpeed(GearRarity drillRarity, GearRarity minerRing,
                                                    int efficiency, float hardness, float speed, int ticks) {
        wear(minerRing);
        var drill = new HandDrill(drillRarity, 0);
        float airborne = (6 * drill.speedMultiplier() + efficiency) / 5;
        assertPass(drill, hardness, airborne, speed, ticks);
    }

    @Test
    void aSlightlySlowerPassStillRequiresAnExtraTick() {
        var drill = new HandDrill(GearRarity.UNCOMMON, 0);
        float justBelow = Math.nextDown(4.2f);
        float justAbove = Math.nextUp(4.2f);
        assertPass(drill, 3.5f, justBelow, justBelow, 26);
        assertPass(drill, 3.5f, justAbove, justAbove, 25);
        assertPass(drill, Math.nextUp(3.5f), 4.2f, 4.2f, 26);
    }

    private void assertPass(HandDrill drill, float hardness, float baseSpeed, float speed, int ticks) {
        var world = new HandDrill.World() {
            @Override public HandDrill.Rock rock(Cell cell) {
                return new HandDrill.Rock("rock", HandDrill.Level.IRON, hardness, false, false, false);
            }
            @Override public float speed(Cell cell) {
                return siege.mining(id, Siege.artifacts(player)).speed(baseSpeed);
            }
            @Override public boolean mine(Cell cell) { return true; }
            @Override public int applyWear() { return 1; }
        };
        var center = new Cell(8, 24, 10);
        var pass = siege.drill(miner, drill, center, HandDrill.Axis.Y, world).orElseThrow();
        assertEquals(ticks, pass.ticks());
        assertEquals(speed, world.speed(center));
    }
}
