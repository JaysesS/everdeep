package dev.jayse.everdeep.siege;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.AutoDrill.Surface.*;
import static dev.jayse.everdeep.siege.HandDrill.Level.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillMixedTest implements AutoDrill.Ground {
    private final Cell core = new Cell(-4, 70, 10);
    private final Cell machine = new Cell(15, 75, 43);
    private final List<Participant.Notice> owner = new ArrayList<>();
    private final List<Participant.Notice> partner = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(30, 1), MINING, true, false, owner::add),
            new Participant(new UUID(30, 2), OVERWORLD, true, false, partner::add));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, Wave.announce(1, 2, core, ZOMBIES)));
    private final Map<Cell, AutoDrill.Target> terrain = new HashMap<>();
    private final Set<Cell> removed = new HashSet<>();
    private final AutoDrill.Rock stone = new AutoDrill.Rock(1.5f, IRON);
    private final AutoDrill.Rock ore = new AutoDrill.Rock(3f, IRON);
    private final AutoDrill.Rock hard = new AutoDrill.Rock(6f, DIAMOND);
    private final AutoDrill.Rock glass = new AutoDrill.Rock(0.3f, IRON);
    private final Cell lava = machine.offset(-1, -1, -1);
    private final Cell wall = machine.offset(1, -1, 1);
    private final Cell air = machine.offset(0, -1, 0);
    private final Cell rareOre = machine.offset(1, -1, 0);
    private HandDrill.Level expectedTool;

    public AutoDrill.Target target(Cell part) {
        return removed.contains(part) ? AIR : terrain.getOrDefault(part, stone);
    }

    public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
        assertEquals(expectedTool, tool);
        var rock = assertInstanceOf(AutoDrill.Rock.class, target(part));
        assertTrue(removed.add(part));
        if (rock == glass) return Optional.of(Map.of());
        if (rock == hard) return Optional.of(Map.of("minecraft:ancient_debris", 1));
        if (rock == ore) return Optional.of(Map.of("minecraft:raw_copper", 3));
        return Optional.of(Map.of("minecraft:cobblestone", 1));
    }

    private AutoDrill.State start(GearRarity rarity) {
        assertTrue(siege.installDrill(MINING, machine, rarity, () -> true));
        assertEquals(64, siege.fuelDrill(machine, 64));
        expectedTool = new HandDrill(rarity, 0).level();
        return siege.drillAt(machine).orElseThrow();
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) siege.runDrill(machine, this, team);
    }

    @ParameterizedTest
    @EnumSource(GearRarity.class)
    void onlyAccessibleRockSetsTimeAndOnlyObstructedColumnsStop(GearRarity rarity) {
        terrain.put(air, AIR);
        terrain.put(lava, BARRIER);
        terrain.put(wall, new AutoDrill.Rock(-1, IRON));
        terrain.put(rareOre, hard);
        terrain.put(machine.offset(-1, -1, 0), ore);
        var initial = start(rarity);
        int area = initial.side() * initial.side();
        int stoneTime = initial.seconds() * 20;
        boolean diamond = expectedTool == DIAMOND;
        int stops = diamond ? 2 : 3;
        run(stoneTime * (diamond ? 4 : 2) - 1);
        assertTrue(removed.isEmpty());
        run(1);
        assertEquals(area - stops - 1, removed.size());
        assertFalse(removed.contains(wall));
        assertFalse(removed.contains(lava));
        assertFalse(removed.contains(air));
        assertEquals(diamond, removed.contains(rareOre));
        var first = owner.getLast().view().assets().stock();
        assertEquals(first, partner.getLast().view().assets().stock());
        assertEquals(BigInteger.valueOf(3), first.get("minecraft:raw_copper"));
        assertEquals(BigInteger.valueOf(area - 5), first.get("minecraft:cobblestone"));
        assertEquals(diamond, first.containsKey("minecraft:ancient_debris"));
        run(stoneTime);
        assertEquals(area * 2 - 2 * stops - 1, removed.size());
        assertTrue(removed.contains(air.offset(0, -1, 0)));
        assertFalse(removed.contains(lava.offset(0, -1, 0)));
        assertFalse(removed.contains(wall.offset(0, -1, 0)));
        assertEquals(diamond, removed.contains(rareOre.offset(0, -1, 0)));
        var after = siege.drillAt(machine).orElseThrow();
        assertEquals(2, after.depth());
        assertEquals(initial.fuel() - removed.size(), after.fuel());
    }

    @Test
    void theEmptyLayerCostsNoFuelAndAnUnloadedCellIsNotAPermanentObstacle() {
        var initial = start(GearRarity.COMMON);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) terrain.put(machine.offset(x, -1, z), AIR);
        }
        terrain.put(wall, UNLOADED);
        run(initial.seconds() * 20);
        assertEquals(initial, siege.drillAt(machine).orElseThrow());
        terrain.put(wall, AIR);
        run(1);
        assertEquals(1, siege.drillAt(machine).orElseThrow().depth());
        assertEquals(initial.fuel(), siege.drillAt(machine).orElseThrow().fuel());
        run(initial.seconds() * 20);
        assertEquals(9, removed.size());
    }

    @Test
    void unloadingTheNeighbourMidLayerDoesNotCountAsDrillingTime() {
        var initial = start(GearRarity.COMMON);
        int ticks = initial.seconds() * 20;
        run(1);
        var started = siege.drillAt(machine).orElseThrow();
        assertEquals(1, started.progress());
        for (int z = -1; z <= 1; z++) terrain.put(machine.offset(1, -1, z), UNLOADED);
        run(ticks - 1);
        assertEquals(started, siege.drillAt(machine).orElseThrow());
        terrain.clear();
        run(1);
        var resumed = siege.drillAt(machine).orElseThrow();
        assertEquals(2, resumed.progress());
        assertEquals(initial.fuel(), resumed.fuel());
        assertTrue(removed.isEmpty());
        run(ticks - 3);
        assertTrue(removed.isEmpty());
        run(1);
        assertEquals(9, removed.size());
        assertEquals(initial.fuel() - 9, siege.drillAt(machine).orElseThrow().fuel());
    }

    @Test
    void drainingLavaAfterTheInitialMeasurementDoesNotReopenItsColumn() {
        terrain.put(lava, BARRIER);
        var initial = start(GearRarity.COMMON);
        run(1);
        terrain.put(lava, AIR);
        run(initial.seconds() * 40 - 1);
        assertEquals(16, removed.size());
        assertFalse(removed.contains(lava.offset(0, -1, 0)));
        assertEquals(initial.fuel() - 16, siege.drillAt(machine).orElseThrow().fuel());
    }

    @Test
    void aFullGlassLayerTakesExactlyOneFifthOfTheStoneTime() {
        var initial = start(GearRarity.COMMON);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) terrain.put(machine.offset(x, -1, z), glass);
        }
        run(initial.seconds() * 20 / 5 - 1);
        assertTrue(removed.isEmpty());
        run(1);
        assertEquals(9, removed.size());
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
        assertEquals(initial.fuel() - 9, siege.drillAt(machine).orElseThrow().fuel());
    }

    @Test
    void aRareDrillRoundsFractionalHardnessUpOnlyForAFractionalTick() {
        start(GearRarity.RARE);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                terrain.put(machine.offset(x, -1, z), new AutoDrill.Rock(1.1f, IRON));
                terrain.put(machine.offset(x, -2, z), new AutoDrill.Rock(1.1001f, IRON));
            }
        }
        run(660);
        assertEquals(49, removed.size());
        run(660);
        assertEquals(49, removed.size());
        run(1);
        assertEquals(98, removed.size());
    }

    @Test
    void aHeavierBlockAppearingDuringDrillingMustWaitForItsOwnDuration() {
        var initial = start(GearRarity.COMMON);
        int ticks = initial.seconds() * 20;
        run(ticks - 1);
        terrain.put(air, ore);
        run(ticks);
        assertTrue(removed.isEmpty());
        run(1);
        assertEquals(9, removed.size());
    }

    @Test
    void dismantlingOnceReturnsTheDeviceAndAllUnspentFuelButNeverTheDeliveredLoot() {
        var initial = start(GearRarity.RARE);
        run(initial.seconds() * 20 + 1);
        var before = siege.drillAt(machine).orElseThrow();
        var delivered = owner.getLast().view().assets().stock();
        assertEquals(1, before.depth());
        assertTrue(before.progress() > 0);
        assertTrue(siege.dismantleDrill(machine, () -> false).isEmpty());
        assertEquals(before, siege.drillAt(machine).orElseThrow());
        var returned = siege.dismantleDrill(machine, () -> {
            assertTrue(siege.dismantleDrill(machine, () -> fail()).isEmpty());
            assertEquals(0, siege.fuelDrill(machine, 1));
            return true;
        }).orElseThrow();
        assertEquals(GearRarity.RARE, returned.rarity());
        assertEquals(before.fuel(), returned.coal() * AutoDrill.BLOCKS_PER_COAL + returned.remainder());
        assertTrue(returned.remainder() >= 0 && returned.remainder() < AutoDrill.BLOCKS_PER_COAL);
        assertTrue(siege.dismantleDrill(machine, () -> fail()).isEmpty());
        assertTrue(siege.drillAt(machine).isEmpty());
        run(initial.seconds() * 20);
        assertEquals(initial.side() * initial.side(), removed.size());
        assertEquals(delivered, siege.view().orElseThrow().assets().stock());
        assertEquals(delivered, partner.getLast().view().assets().stock());
        assertTrue(siege.installDrill(MINING, machine, returned.rarity(), returned.remainder(), () -> true));
        var reinstalled = siege.drillAt(machine).orElseThrow();
        assertEquals(returned.remainder(), reinstalled.fuel());
        assertEquals(0, reinstalled.progress());
        assertEquals(0, reinstalled.depth());
        int whole = Math.toIntExact(returned.coal());
        assertEquals(whole, siege.fuelDrill(machine, whole));
        assertEquals(before.fuel(), siege.drillAt(machine).orElseThrow().fuel());
    }

    @Test
    void aCompletelyBlockedLayerNeverMinesBelowIt() {
        var initial = start(GearRarity.COMMON);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) terrain.put(machine.offset(x, -1, z), BARRIER);
        }
        run(initial.seconds() * 20 * 2);
        var stopped = siege.drillAt(machine).orElseThrow();
        assertEquals(0, stopped.depth());
        assertEquals(initial.fuel(), stopped.fuel());
        assertTrue(removed.isEmpty());
        assertFalse(siege.runDrill(machine, this, team));
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
    }

    @Test
    void aDiamondDrillLeavesTheRenewableObsidianFrameAndAnotherMachineAlone() {
        var exit = machine.offset(4, -4, 2);
        siege.restoreExpeditions(new Expeditions(exit, Map.of()));
        var frame = machine.offset(0, -1, 0);
        assertTrue(MiningPortals.frame(exit, frame));
        terrain.put(frame, hard);
        var lower = machine.offset(2, -1, 0);
        assertTrue(siege.installDrill(MINING, lower, GearRarity.COMMON, () -> true));
        var state = start(GearRarity.RARE);
        run(state.seconds() * 20 * 4);
        assertFalse(removed.contains(frame));
        assertFalse(removed.contains(lower));
        assertFalse(removed.contains(frame.offset(0, -1, 0)));
        assertFalse(removed.contains(lower.offset(0, -1, 0)));
        assertTrue(removed.contains(machine.offset(-1, -2, 0)));
        assertTrue(siege.drillAt(lower).isPresent());
    }

    @Test
    void fullStacksAndPartialFuelAreSeparatedAtDismantling() {
        var initial = start(GearRarity.COMMON);
        assertEquals(70, siege.fuelDrill(machine, 70));
        run(initial.seconds() * 20);
        var packed = siege.dismantleDrill(machine, () -> true).orElseThrow();
        var stacks = new ArrayList<Integer>();
        packed.returnCoal(stacks::add);
        assertTrue(stacks.size() > 1);
        assertTrue(stacks.stream().allMatch(n -> n > 0 && n <= 64));
        long whole = stacks.stream().mapToLong(Integer::longValue).sum();
        assertEquals(whole, packed.coal());
        assertEquals(134L * AutoDrill.BLOCKS_PER_COAL - removed.size(),
                whole * AutoDrill.BLOCKS_PER_COAL + packed.remainder());
    }

    @Test
    void oneBlockCanProduceSeveralItemsOrNoneAndStillConsumesOneUnitOfFuel() {
        var state = start(GearRarity.COMMON);
        terrain.put(air, glass);
        terrain.put(wall, ore);
        run(state.seconds() * 40);
        assertEquals(9, removed.size());
        assertEquals(state.fuel() - 9, siege.drillAt(machine).orElseThrow().fuel());
        assertEquals(Map.of("minecraft:raw_copper", BigInteger.valueOf(3), "minecraft:cobblestone", BigInteger.valueOf(7)),
                siege.view().orElseThrow().assets().stock());
    }
}
