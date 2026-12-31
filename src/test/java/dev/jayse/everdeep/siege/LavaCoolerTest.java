package dev.jayse.everdeep.siege;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static dev.jayse.everdeep.siege.LavaCooler.Target.*;
import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class LavaCoolerTest implements LavaCooler.World {
    private final Siege siege = new Siege(ZOMBIES);
    private final Participant player = new Participant(new UUID(31, 1), MINING, true, false, notice -> {});
    private final Cell source = new Cell(-16, 8, 24);
    private final Cell flow = source.offset(1, 0, 0);
    private final Cell neighbour = source.offset(0, 0, 1);
    private final Map<Cell, LavaCooler.Target> blocks = new HashMap<>(Map.of(
            source, SOURCE, flow, FLOW, neighbour, SOURCE));
    private final Set<Cell> stone = new HashSet<>();
    private boolean denied;

    @Override public LavaCooler.Target target(Cell pos) { return blocks.getOrDefault(pos, OTHER); }

    @Override public boolean replaceWithStone(Cell pos) {
        assertTrue(target(pos) == SOURCE || target(pos) == FLOW);
        if (denied) return false;
        assertTrue(stone.add(pos));
        blocks.remove(pos);
        return true;
    }

    @ParameterizedTest
    @CsvSource({"COMMON,8", "UNCOMMON,16", "RARE,24", "EPIC,32", "LEGENDARY,48"})
    void scenario31OnlyTheSelectedSourceOrFlowChangesAndEachCostsOneUse(GearRarity rarity, int capacity) {
        assertEquals(capacity, new LavaCooler(rarity, 0).remaining());
        var cooler = new LavaCooler(rarity, capacity - 2);
        var oneLeft = siege.cool(player, cooler, source, this);
        assertEquals(1, oneLeft.remaining());
        assertEquals(Set.of(source), stone);
        assertEquals(Map.of(flow, FLOW, neighbour, SOURCE), blocks);
        var empty = siege.cool(player, oneLeft, flow, this);
        assertEquals(0, empty.remaining());
        assertEquals(rarity, empty.rarity());
        assertEquals(empty, siege.cool(player, empty, neighbour, this));
        assertEquals(Map.of(neighbour, SOURCE), blocks);
        assertEquals(Set.of(source, flow), stone);
    }

    @Test
    void failedOrRepeatedAttemptsDoNotDrainAnExtraCharge() {
        var tool = new LavaCooler(GearRarity.COMMON, 6);
        var other = new Participant(new UUID(31, 2), MINING, true, false, notice -> {});
        denied = true;
        assertEquals(tool, siege.cool(player, tool, source, this));
        assertEquals(SOURCE, target(source));
        denied = false;
        assertEquals(tool, siege.cool(other, tool, flow.offset(0, -1, 0), this));
        assertEquals(1, siege.cool(player, tool, source, this).remaining());
        assertEquals(tool, siege.cool(other, tool, source, this));
        assertEquals(Set.of(source), stone);
    }

    @Test
    void spectatorsFallenPlayersAndMinersWaitingToReturnCannotCoolLava() {
        var tool = new LavaCooler(GearRarity.RARE, 0);
        for (var miner : List.of(
                new Participant(player.id(), MINING, true, true, notice -> {}),
                new Participant(player.id(), OVERWORLD, false, false, notice -> {}),
                new Participant(player.id(), OVERWORLD, true, false, true, notice -> {}, () -> {}))) {
            assertEquals(tool, siege.cool(miner, tool, flow, this));
        }
        assertTrue(stone.isEmpty());
    }

    @Test
    void thePauseFreezesBothWorldsAndTheClosedMineStaysOffLimitsInBattle() {
        var core = new Cell(0, 68, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var active = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var home = new Participant(player.id(), OVERWORLD, true, false, notice -> {});
        var tool = new LavaCooler(GearRarity.COMMON, 2);
        assertTrue(active.pauseIfNeeded(List.of()));
        assertEquals(tool, active.cool(player, tool, source, this));
        assertEquals(tool, active.cool(home, tool, source, this));
        assertTrue(active.resume(home.id(), active.battleId(), List.of(home)));
        assertTrue(active.advance(wave.preparationTicks(), List.of(home)));
        assertEquals(tool, active.cool(player, tool, source, this));
        var late = new Participant(new UUID(31, 3), OVERWORLD, true, false, notice -> {});
        assertEquals(tool, active.cool(late, tool, source, this));
        assertTrue(stone.isEmpty());
        assertEquals(5, active.cool(home, tool, source, this).remaining());
        assertEquals(Set.of(source), stone);
    }

    @Test
    void theSameCoordinatesInTheMineDoNotBelongToTheOverworldCore() {
        var wave = Wave.announce(1, 1, source, ZOMBIES);
        var active = new Siege(ZOMBIES, Siege.View.preparation(source, 1000, wave));
        var home = new Participant(player.id(), OVERWORLD, true, false, notice -> {});
        var tool = new LavaCooler(GearRarity.COMMON, 7);
        assertEquals(tool, active.cool(home, tool, source, this));
        assertEquals(tool, active.cool(home, tool, flow, this));
        assertTrue(stone.isEmpty());
        assertEquals(0, active.cool(player, tool, flow, this).remaining());
        assertEquals(Set.of(flow), stone);
    }
}
