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

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class HandDrillTest implements HandDrill.World {
    private final Siege siege = new Siege(ZOMBIES);
    private final Cell center = new Cell(10, 70, 5);
    private final Participant miner = new Participant(new UUID(29, 1), OVERWORLD, true, false, notice -> {});
    private final Map<Cell, HandDrill.Rock> blocks = new HashMap<>();
    private final List<Cell> broken = new ArrayList<>();
    private final List<String> drops = new ArrayList<>();
    private int wear;
    private Cell denied;
    private HandDrill drill = new HandDrill(GearRarity.COMMON, 0);

    @Override public HandDrill.Rock rock(Cell cell) { return blocks.get(cell); }

    @Override public float speed(Cell cell) { return 6f * drill.speedMultiplier(); }

    @Override public boolean mine(Cell cell) {
        if (cell.equals(denied)) return false;
        var ore = blocks.remove(cell);
        broken.add(cell);
        drops.add(ore.id().equals("iron_ore") ? "raw_iron" : "cobblestone");
        return true;
    }

    @Override public void damage() { wear++; }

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
        var pass = siege.drill(miner, drill, center, HandDrill.Axis.Z, this).orElseThrow();

        assertEquals(15, pass.ticks());
        assertFalse(pass.advance(14, this));
        assertEquals(0, wear);
        assertTrue(drops.isEmpty());
        assertTrue(pass.advance(1, this));
        assertEquals(List.of(behind), List.copyOf(blocks.keySet()));
        assertEquals(9, wear);
        assertEquals(1, drops.stream().filter("raw_iron"::equals).count());
        assertEquals(8, drops.stream().filter("cobblestone"::equals).count());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,600,1,8,IRON", "UNCOMMON,900,1.25,6,IRON", "RARE,1350,1.5,5,DIAMOND",
            "EPIC,2000,1.75,5,DIAMOND", "LEGENDARY,3000,2,4,DIAMOND"})
    void scenario29SpeedOnStoneAndMiningLevelInBothWorlds(GearRarity rarity, int durability, float speed,
                                                         int ticks, HandDrill.Level tier) {
        drill = new HandDrill(rarity, 0);
        assertEquals(durability, drill.durability());
        assertEquals(speed, drill.speedMultiplier());
        assertEquals(tier, drill.level());
        for (var dimension : List.of(OVERWORLD, MINING)) {
            var player = new Participant(miner.id(), dimension, true, false, notice -> {});
            stone(center);
            var hard = center.offset(1, 0, 0);
            blocks.put(hard, new HandDrill.Rock("ancient_debris", HandDrill.Level.DIAMOND, 30, false, false, false));
            var pass = siege.drill(player, drill, center, HandDrill.Axis.Y, this).orElseThrow();
            int cost = tier == HandDrill.Level.IRON ? ticks : (int) Math.ceil(150 / speed);
            assertEquals(cost, pass.ticks());
            assertTrue(pass.advance(cost, this));
            assertFalse(blocks.containsKey(center));
            assertEquals(tier == HandDrill.Level.IRON, blocks.containsKey(hard));
            blocks.clear();
            stone(center);
            var stone = siege.drill(player, drill, center, HandDrill.Axis.Y, this).orElseThrow();
            assertEquals(ticks, stone.ticks());
            assertTrue(stone.advance(ticks, this));
            assertTrue(blocks.isEmpty());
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
        var pass = siege.drill(miner, drill, center, axis, this).orElseThrow();
        assertTrue(pass.advance(pass.ticks(), this));
        assertEquals(9, wear);
        assertTrue(broken.containsAll(plane));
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
        assertTrue(siege.drill(player, drill, center, HandDrill.Axis.Y, this).isEmpty());
        var firstCorner = center.offset(-1, 0, -1);
        stone(firstCorner);
        drill = new HandDrill(GearRarity.COMMON, 599);
        var pass = siege.drill(player, drill, center, HandDrill.Axis.Y, this).orElseThrow();
        assertEquals(8, pass.ticks());
        assertTrue(pass.advance(8, this));
        assertEquals(List.of(firstCorner), broken);
        assertEquals(1, wear);
        assertEquals(protectedCells, blocks);
    }

    @Test
    void twoRemainingUsesGoToCenterThenFirstSuccessfulNeighbourOnlyOnce() {
        drill = new HandDrill(GearRarity.RARE, 1348);
        var first = center.offset(0, -1, 0);
        var second = center.offset(-1, 0, 0);
        for (var cell : List.of(center, first, second, center.offset(1, 0, 0), center.offset(-1, -1, 0))) stone(cell);
        var pass = siege.drill(miner, drill, center, HandDrill.Axis.Z, this).orElseThrow();
        denied = first;
        assertTrue(pass.advance(pass.ticks(), this));
        assertEquals(List.of(center, second), broken);
        stone(center);
        pass.advance(pass.ticks(), this);
        assertTrue(blocks.containsKey(center));
        assertEquals(2, wear);
        assertEquals(2, drops.size());
    }

    @Test
    void anOverlappingPassCannotHarvestAnotherPlayersDropsOrMineANewWall() {
        var other = new Participant(new UUID(29, 2), OVERWORLD, true, false, notice -> {});
        var changed = center.offset(1, 0, 0);
        stone(center);
        stone(changed);
        var first = siege.drill(miner, drill, center, HandDrill.Axis.Z, this).orElseThrow();
        var second = siege.drill(other, drill, center, HandDrill.Axis.Z, this).orElseThrow();
        blocks.put(changed, new HandDrill.Rock("stone", HandDrill.Level.IRON, 1.5f, false, false, true));
        assertTrue(first.advance(first.ticks(), this));
        assertTrue(second.advance(second.ticks(), this));
        assertTrue(blocks.containsKey(changed));
        assertEquals(List.of(center), broken);
        assertEquals(1, wear);
    }

    @Test
    void coreFootprintOnlyProtectsTheOverworld() {
        var active = new Siege(ZOMBIES, Siege.View.preparation(center, 1000, Wave.announce(1, 1, center, ZOMBIES)));
        stone(center);
        stone(center.offset(1, 0, 1));
        assertTrue(active.drill(miner, drill, center, HandDrill.Axis.Y, this).isEmpty());
        var inMine = new Participant(miner.id(), MINING, true, false, notice -> {});
        var pass = active.drill(inMine, drill, center, HandDrill.Axis.Y, this).orElseThrow();
        assertTrue(pass.advance(pass.ticks(), this));
        assertEquals(2, wear);
    }

    @Test
    void pausingAfterTheFirstTickCancelsThePassBeforeItCanChangeTheWorld() {
        var active = new Siege(ZOMBIES, Siege.View.preparation(center.offset(12, 0, 0), 1000,
                Wave.announce(1, 1, center.offset(12, 0, 0), ZOMBIES)));
        stone(center);
        var pass = active.drill(miner, drill, center, HandDrill.Axis.X, this).orElseThrow();
        assertFalse(pass.advance(1, this));
        assertTrue(active.pauseIfNeeded(List.of()));
        assertTrue(active.drill(miner, drill, center, HandDrill.Axis.X, this).isEmpty());
        pass.advance(pass.ticks(), this);
        assertTrue(blocks.containsKey(center));
        assertEquals(0, wear);
    }

    @Test
    void neitherObserversNorWornOutDrillsCanBegin() {
        stone(center);
        var spectator = new Participant(miner.id(), OVERWORLD, true, true, notice -> {});
        assertTrue(siege.drill(spectator, drill, center, HandDrill.Axis.X, this).isEmpty());
        var worn = new HandDrill(GearRarity.COMMON, 600);
        assertTrue(siege.drill(miner, worn, center, HandDrill.Axis.X, this).isEmpty());
        assertTrue(blocks.containsKey(center));
        assertEquals(0, wear);
    }
}
