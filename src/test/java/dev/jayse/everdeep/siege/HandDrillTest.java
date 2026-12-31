package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class HandDrillTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final Cell center = new Cell(10, 70, 5);
    private final Participant miner = new Participant(new UUID(29, 1), OVERWORLD, true, false, notice -> {});
    private final Map<Cell, HandDrill.Rock> blocks = new HashMap<>();
    private HandDrill drill = new HandDrill(GearRarity.COMMON, 0);
    private final Miner firstMiner = new Miner();

    private final class Miner implements HandDrill.World {
        private final List<Cell> broken = new ArrayList<>();
        private final List<String> drops = new ArrayList<>();
        private int wear;
        private boolean creative;
        private Cell denied;

        @Override public HandDrill.Rock rock(Cell cell) { return blocks.get(cell); }

        @Override public float speed(Cell cell) { return 6f * drill.speedMultiplier(); }

        @Override public boolean mine(Cell cell) {
            if (cell.equals(denied)) return false;
            var ore = blocks.remove(cell);
            broken.add(cell);
            if (!creative) drops.add(ore.id().equals("iron_ore") ? "raw_iron" : "cobblestone");
            return true;
        }

        @Override public int applyWear() {
            if (creative) return 0;
            wear++;
            return 1;
        }
    }

    @Test
    void creativePassWithOneRemainingUseCanClearTheFullSquareWithoutDropsOrWear() {
        drill = new HandDrill(GearRarity.COMMON, 599);
        firstMiner.creative = true;
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) stone(center.offset(x, y, 0));
        }
        var pass = siege.drill(miner, drill, center, HandDrill.Axis.Z, firstMiner).orElseThrow();
        assertTrue(pass.advance(pass.ticks(), firstMiner));
        assertEquals(9, pass.mined());
        assertTrue(blocks.isEmpty());
        assertTrue(firstMiner.drops.isEmpty());
        assertEquals(0, firstMiner.wear);
    }

    private void stone(Cell cell) {
        blocks.put(cell, new HandDrill.Rock("stone", HandDrill.Level.IRON, 1.5f, false, false, false));
    }

    @Test
    void scenario29OneCycleForTheWholeWallWaitsForTheSlowestBlock() {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) stone(center.offset(x, y, 0));
        }
        var corner = center.offset(1, 1, 0);
        blocks.put(corner, new HandDrill.Rock("iron_ore", HandDrill.Level.IRON, 3f, false, false, false));
        var behind = center.offset(0, 0, 1);
        stone(behind);
        var pass = siege.drill(miner, drill, center, HandDrill.Axis.Z, firstMiner).orElseThrow();

        var oreOnly = siege.drill(miner, drill, corner.offset(1, 1, 0), HandDrill.Axis.Z, firstMiner).orElseThrow();
        assertTrue(pass.ticks() > 1);
        assertEquals(oreOnly.ticks(), pass.ticks());
        assertFalse(pass.advance(pass.ticks() - 1, firstMiner));
        assertEquals(0, firstMiner.wear);
        assertTrue(firstMiner.drops.isEmpty());
        assertTrue(pass.advance(1, firstMiner));
        assertEquals(List.of(behind), List.copyOf(blocks.keySet()));
        assertEquals(9, firstMiner.wear);
        assertEquals(1, firstMiner.drops.stream().filter("raw_iron"::equals).count());
        assertEquals(8, firstMiner.drops.stream().filter("cobblestone"::equals).count());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,8,15", "UNCOMMON,6,12", "RARE,5,10", "EPIC,5,9", "LEGENDARY,4,8"})
    void firstModelStoneAndIronOreTimings(GearRarity rarity, int stoneTicks, int oreTicks) {
        drill = new HandDrill(rarity, 0);
        stone(center);
        var stone = siege.drill(miner, drill, center, HandDrill.Axis.Y, firstMiner).orElseThrow();
        assertEquals(stoneTicks, stone.ticks());
        blocks.put(center, new HandDrill.Rock("iron_ore", HandDrill.Level.IRON, 3f, false, false, false));
        var ore = siege.drill(miner, drill, center, HandDrill.Axis.Y, firstMiner).orElseThrow();
        assertEquals(oreTicks, ore.ticks());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,600,1,IRON", "UNCOMMON,900,1.25,IRON", "RARE,1350,1.5,DIAMOND",
            "EPIC,2000,1.75,DIAMOND", "LEGENDARY,3000,2,DIAMOND"})
    void scenario29SpeedOnStoneAndMiningLevelInBothWorlds(GearRarity rarity, int durability, float speed,
                                                         HandDrill.Level tier) {
        drill = new HandDrill(rarity, 0);
        assertEquals(durability, drill.durability());
        assertEquals(speed, drill.speedMultiplier());
        assertEquals(tier, drill.level());
        for (var dimension : List.of(OVERWORLD, MINING)) {
            var player = new Participant(miner.id(), dimension, true, false, notice -> {});
            stone(center);
            var stone = siege.drill(player, drill, center, HandDrill.Axis.Y, firstMiner).orElseThrow();
            var hard = center.offset(1, 0, 0);
            blocks.put(hard, new HandDrill.Rock("ancient_debris", HandDrill.Level.DIAMOND, 30, false, false, false));
            var pass = siege.drill(player, drill, center, HandDrill.Axis.Y, firstMiner).orElseThrow();
            if (tier == HandDrill.Level.IRON) assertEquals(stone.ticks(), pass.ticks());
            else assertTrue(pass.ticks() > stone.ticks());
            assertTrue(pass.advance(pass.ticks(), firstMiner));
            assertFalse(blocks.containsKey(center));
            assertEquals(tier == HandDrill.Level.IRON, blocks.containsKey(hard));
            blocks.clear();
        }
    }

    @ParameterizedTest
    @EnumSource(HandDrill.Axis.class)
    void onlyThePlaneOfTheChosenFaceChanges(HandDrill.Axis axis) {
        var plane = new ArrayList<Cell>();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    var cell = center.offset(x, y, z);
                    stone(cell);
                    if (axis == HandDrill.Axis.X ? x == 0 : axis == HandDrill.Axis.Y ? y == 0 : z == 0) plane.add(cell);
                }
            }
        }
        var pass = siege.drill(miner, drill, center, axis, firstMiner).orElseThrow();
        assertTrue(pass.advance(pass.ticks(), firstMiner));
        assertEquals(9, firstMiner.wear);
        assertTrue(firstMiner.broken.containsAll(plane));
        assertEquals(18, blocks.size());
    }

    @ParameterizedTest
    @EnumSource(value = Siege.Dimension.class, names = {"OVERWORLD", "MINING"})
    void protectedCellsAndUnharvestableRockAreSkippedEvenOnTheLastUse(Siege.Dimension dimension) {
        var player = new Participant(miner.id(), dimension, true, false, notice -> {});
        var iron = HandDrill.Level.IRON;
        blocks.put(center, new HandDrill.Rock("chest", iron, 2, false, true, false));
        blocks.put(center.offset(1, 0, 0), new HandDrill.Rock("placed", iron, 2, false, false, true));
        blocks.put(center.offset(-1, 0, 0), new HandDrill.Rock("water", iron, 100, true, false, false));
        blocks.put(center.offset(0, 0, 1), new HandDrill.Rock("bedrock", iron, -1, false, false, false));
        blocks.put(center.offset(0, 0, -1), new HandDrill.Rock("obsidian", HandDrill.Level.DIAMOND, 50, false, false, false));
        var protectedCells = Map.copyOf(blocks);
        assertTrue(siege.drill(player, drill, center, HandDrill.Axis.Y, firstMiner).isEmpty());
        var firstCorner = center.offset(-1, 0, -1);
        stone(firstCorner);
        drill = new HandDrill(GearRarity.COMMON, 599);
        var pass = siege.drill(player, drill, center, HandDrill.Axis.Y, firstMiner).orElseThrow();
        assertTrue(pass.advance(pass.ticks(), firstMiner));
        assertEquals(List.of(firstCorner), firstMiner.broken);
        assertEquals(1, firstMiner.wear);
        assertEquals(protectedCells, blocks);
    }

    @Test
    void twoRemainingUsesGoToCenterThenFirstSuccessfulNeighbourOnlyOnce() {
        drill = new HandDrill(GearRarity.RARE, 1348);
        var first = center.offset(0, -1, 0);
        var second = center.offset(-1, 0, 0);
        for (var cell : List.of(center, first, second, center.offset(1, 0, 0), center.offset(-1, -1, 0))) stone(cell);
        var pass = siege.drill(miner, drill, center, HandDrill.Axis.Z, firstMiner).orElseThrow();
        firstMiner.denied = first;
        assertTrue(pass.advance(pass.ticks(), firstMiner));
        assertEquals(List.of(center, second), firstMiner.broken);
        stone(center);
        pass.advance(pass.ticks(), firstMiner);
        assertTrue(blocks.containsKey(center));
        assertEquals(2, firstMiner.wear);
        assertEquals(2, firstMiner.drops.size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyTheFirstToFinishGetsTheDropAndPaysWear(boolean firstWins) {
        var other = new Participant(new UUID(29, 2), OVERWORLD, true, false, notice -> {});
        var secondMiner = new Miner();
        var changed = center.offset(1, 0, 0);
        stone(center);
        stone(changed);
        var first = siege.drill(miner, drill, center, HandDrill.Axis.Z, firstMiner).orElseThrow();
        var second = siege.drill(other, drill, center, HandDrill.Axis.Z, secondMiner).orElseThrow();
        blocks.put(changed, new HandDrill.Rock("stone", HandDrill.Level.IRON, 1.5f, false, false, true));
        if (firstWins) assertTrue(first.advance(first.ticks(), firstMiner));
        assertTrue(second.advance(second.ticks(), secondMiner));
        if (!firstWins) assertTrue(first.advance(first.ticks(), firstMiner));
        assertTrue(blocks.containsKey(changed));
        assertFalse(blocks.containsKey(center));
        assertEquals(firstWins ? 1 : 0, first.mined());
        assertEquals(firstWins ? 0 : 1, second.mined());
        var winner = firstWins ? firstMiner : secondMiner;
        var loser = firstWins ? secondMiner : firstMiner;
        assertEquals(List.of(center), winner.broken);
        assertEquals(List.of("cobblestone"), winner.drops);
        assertEquals(1, winner.wear);
        assertTrue(loser.broken.isEmpty());
        assertTrue(loser.drops.isEmpty());
        assertEquals(0, loser.wear);
    }

    @Test
    void coreFootprintOnlyProtectsTheOverworld() {
        var active = new Siege(ZOMBIES, Siege.View.preparation(center, 1000, Wave.announce(1, 1, center, ZOMBIES)));
        stone(center);
        stone(center.offset(1, 0, 1));
        assertTrue(active.drill(miner, drill, center, HandDrill.Axis.Y, firstMiner).isEmpty());
        var inMine = new Participant(miner.id(), MINING, true, false, notice -> {});
        var pass = active.drill(inMine, drill, center, HandDrill.Axis.Y, firstMiner).orElseThrow();
        assertTrue(pass.advance(pass.ticks(), firstMiner));
        assertEquals(2, firstMiner.wear);
    }

    @Test
    void pausingAfterTheFirstTickCancelsThePassBeforeItCanChangeTheWorld() {
        var active = new Siege(ZOMBIES, Siege.View.preparation(center.offset(12, 0, 0), 1000,
                Wave.announce(1, 1, center.offset(12, 0, 0), ZOMBIES)));
        stone(center);
        var pass = active.drill(miner, drill, center, HandDrill.Axis.X, firstMiner).orElseThrow();
        assertFalse(pass.advance(1, firstMiner));
        assertTrue(active.pauseIfNeeded(List.of()));
        assertTrue(active.drill(miner, drill, center, HandDrill.Axis.X, firstMiner).isEmpty());
        pass.advance(pass.ticks(), firstMiner);
        assertTrue(blocks.containsKey(center));
        assertEquals(0, firstMiner.wear);
    }

    @Test
    void neitherObserversNorWornOutDrillsCanBegin() {
        stone(center);
        var spectator = new Participant(miner.id(), OVERWORLD, true, true, notice -> {});
        assertTrue(siege.drill(spectator, drill, center, HandDrill.Axis.X, firstMiner).isEmpty());
        var worn = new HandDrill(GearRarity.COMMON, 600);
        assertTrue(siege.drill(miner, worn, center, HandDrill.Axis.X, firstMiner).isEmpty());
        assertTrue(blocks.containsKey(center));
        assertEquals(0, firstMiner.wear);
    }
}
