package dev.jayse.everdeep.siege;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillTest implements AutoDrill.Ground {
    private static final String STONE = "minecraft:cobblestone";
    private final Cell core = new Cell(-4, 70, 10);
    private final Cell machine = new Cell(15, 75, 43);
    private final List<Participant.Notice> owner = new ArrayList<>();
    private final List<Participant.Notice> partner = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(30, 1), MINING, true, false, owner::add),
            new Participant(new UUID(30, 2), OVERWORLD, true, false, partner::add));
    private final Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 18000, Wave.announce(1, 2, core, ZOMBIES)));
    private final Set<Cell> removed = new HashSet<>();

    @Override public AutoDrill.Target target(Cell part) {
        return removed.contains(part) ? AutoDrill.Surface.AIR : new AutoDrill.Rock(1.5f, HandDrill.Level.IRON);
    }

    @Override public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
        assertTrue(removed.add(part), "mined twice " + part);
        return Optional.of(Map.of(STONE, 1));
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) siege.runDrill(machine, this, team);
    }

    @Test
    void scenario30OneFueledLayerAppearsInBothViewsOfTheCore() {
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        int ticks = siege.drillAt(machine).orElseThrow().seconds() * 20;
        run(ticks);
        assertTrue(removed.isEmpty());
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
        assertEquals(1, siege.fuelDrill(machine, 1));
        long before = siege.drillAt(machine).orElseThrow().fuel();
        run(ticks - 1);
        assertTrue(removed.isEmpty());
        run(1);
        var drill = siege.drillAt(machine).orElseThrow();
        assertEquals(1, drill.depth());
        assertEquals(before - 9, drill.fuel());
        assertEquals(9, removed.size());
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) assertTrue(removed.contains(machine.offset(x, -1, z)));
        }
        var expected = Map.of(STONE, BigInteger.valueOf(9));
        assertEquals(expected, owner.getLast().view().assets().stock());
        assertEquals(expected, partner.getLast().view().assets().stock());
        assertEquals(expected, siege.view().orElseThrow().assets().stock());
        var recipient = team.getLast();
        var token = new UUID(30, 3);
        assertTrue(siege.openStorage(recipient, core, token));
        assertEquals(9, siege.withdraw(recipient.id(), token, 0, STONE, count -> count, team));
        assertEquals(0, siege.withdraw(recipient.id(), token, 0, STONE, count -> fail(), team));
        assertTrue(owner.getLast().view().assets().stock().isEmpty());
        assertTrue(partner.getLast().view().assets().stock().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Siege.Dimension.class, names = "MINING", mode = EnumSource.Mode.EXCLUDE)
    void installingOutsideTheMineNeverPlacesOrSpendsTheItem(Siege.Dimension dimension) {
        assertFalse(siege.installDrill(dimension, machine, GearRarity.COMMON, () -> fail("placed outside the mine")));
        assertTrue(siege.drillAt(machine).isEmpty());
        assertEquals(0, siege.fuelDrill(machine, 1));
    }

    @Test
    void failedOrRepeatedPlacementCannotCreateOrResetAMachine() {
        assertFalse(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> false));
        assertTrue(siege.drillAt(machine).isEmpty());
        assertTrue(siege.installDrill(MINING, machine, GearRarity.EPIC, () -> true));
        assertEquals(2, siege.fuelDrill(machine, 2));
        var before = siege.drillAt(machine).orElseThrow();
        assertFalse(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> fail("replaced")));
        assertEquals(0, siege.fuelDrill(machine, -1));
        assertEquals(before, siege.drillAt(machine).orElseThrow());
    }

    @Test
    void fuelAndTerrainAreUntouchedUntilACoreExists() {
        var idle = new Siege(ZOMBIES);
        assertTrue(idle.installDrill(MINING, machine, GearRarity.UNCOMMON, () -> true));
        assertEquals(2, idle.fuelDrill(machine, 2));
        var state = idle.drillAt(machine).orElseThrow();
        for (int i = 0; i <= state.seconds() * 20; i++) assertFalse(idle.runDrill(machine, this, team));
        assertEquals(state, idle.drillAt(machine).orElseThrow());
        assertTrue(removed.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,3", "UNCOMMON,5", "RARE,7", "EPIC,9", "LEGENDARY,11"})
    void everyGradeMinesTheSquareDirectlyBelowItsCenter(GearRarity rarity, int side) {
        assertTrue(siege.installDrill(MINING, machine, rarity, () -> true));
        siege.fuelDrill(machine, side * side);
        var state = siege.drillAt(machine).orElseThrow();
        assertEquals(side, state.side());
        assertEquals(rarity, state.rarity());
        run(state.seconds() * 20);
        for (int x = -side / 2; x <= side / 2; x++) {
            for (int z = -side / 2; z <= side / 2; z++) assertTrue(removed.contains(machine.offset(x, -1, z)));
        }
        assertEquals(side * side, removed.size());
        assertEquals(state.fuel() - removed.size(), siege.drillAt(machine).orElseThrow().fuel());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,60,15,135", "UNCOMMON,50,18,450", "RARE,45,20,980", "EPIC,40,22,1782", "LEGENDARY,30,30,3630"})
    void firstModelFifteenMinutesOnSolidStone(GearRarity rarity, int seconds, int layers, int expected) {
        assertTrue(siege.installDrill(MINING, machine, rarity, () -> true));
        assertEquals(64, siege.fuelDrill(machine, 64));
        var charged = siege.drillAt(machine).orElseThrow();
        assertEquals(seconds, charged.seconds());
        run(15 * 60 * 20);
        assertEquals(expected, removed.size());
        var after = siege.drillAt(machine).orElseThrow();
        assertEquals(layers, after.depth());
        assertEquals(charged.fuel() - expected, after.fuel());
        assertEquals(BigInteger.valueOf(expected), partner.getLast().view().assets().stock().get(STONE));
        assertEquals(partner.getLast().view().assets(), owner.getLast().view().assets());
    }

    @Test
    void noChargeOnFailedRemovalAndNoDuplicateOnRetry() {
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        siege.fuelDrill(machine, 1);
        var charged = siege.drillAt(machine).orElseThrow();
        run(charged.seconds() * 20 - 1);
        var broken = new AutoDrill.Ground() {
            public AutoDrill.Target target(Cell part) { return new AutoDrill.Rock(1.5f, HandDrill.Level.IRON); }
            public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
                assertFalse(siege.runDrill(machine, this, team));
                return Optional.empty();
            }
        };
        siege.runDrill(machine, broken, team);
        assertTrue(siege.view().orElseThrow().assets().stock().isEmpty());
        assertEquals(charged.fuel(), siege.drillAt(machine).orElseThrow().fuel());
        run(1);
        assertEquals(9, removed.size());
        assertEquals(charged.fuel() - 9, siege.drillAt(machine).orElseThrow().fuel());
    }

    @Test
    void aReplacedMachineCanNoLongerMineOrAcceptFuel() {
        assertTrue(siege.installDrill(MINING, machine, GearRarity.UNCOMMON, () -> true));
        siege.fuelDrill(machine, 1);
        var state = siege.drillAt(machine).orElseThrow();
        run(state.seconds() * 20 - 1);
        assertTrue(siege.removeDrill(machine));
        assertFalse(siege.removeDrill(machine));
        assertTrue(siege.drillAt(machine).isEmpty());
        assertEquals(0, siege.fuelDrill(machine, 1));
        assertFalse(siege.runDrill(machine, this, team));
        assertTrue(removed.isEmpty());
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(0, siege.drillAt(machine).orElseThrow().fuel());
    }

    @ParameterizedTest
    @CsvSource({"COMMON,15,30,false", "UNCOMMON,18,36,false", "RARE,20,40,false", "EPIC,22,45,true",
            "LEGENDARY,30,60,true"})
    void scenario47FirstModelCanOneChargeLiftTheMinerFromTheDrilledShaft(
            GearRarity rarity, int shortDepth, int longDepth, boolean both) {
        assertTrue(siege.installDrill(MINING, machine, rarity, () -> true));
        assertEquals(64, siege.fuelDrill(machine, 64));
        run(15 * 60 * 20);
        int shortShaft = siege.drillAt(machine).orElseThrow().depth();
        assertEquals(shortDepth, shortShaft);
        assertEquals(64, siege.fuelDrill(machine, 64));
        run(15 * 60 * 20);
        int longShaft = siege.drillAt(machine).orElseThrow().depth();
        assertEquals(longDepth, longShaft);

        double lift = 0;
        var pack = new Jetpack(rarity, 0);
        while (pack.remaining() > 0) {
            var step = siege.thrust(team.getFirst(), pack, true, true).orElseThrow();
            lift += step.rise();
            pack = step.pack();
        }
        assertTrue(lift >= shortShaft);
        assertEquals(both, lift >= longShaft);
        if (both) assertEquals(4, lift - longShaft, 1e-9);
    }

    @Test
    void aFullSeriesAndBothRingsNeverShortenAnAutomaticDrillCycle() {
        var miner = new TestBags.Player();
        miner.inventory.put(0, new TestBags.Stack("miner_ring"));
        miner.inventory.put(1, new TestBags.Stack("prospector_ring"));
        var worn = Siege.artifacts(miner);
        var owner = team.getFirst().id();
        int steady = siege.mining(owner, worn).percent();
        assertTrue(steady > 0);
        assertTrue(siege.installDrill(MINING, machine, GearRarity.COMMON, () -> true));
        assertEquals(1, siege.fuelDrill(machine, 1));
        int ticks = siege.drillAt(machine).orElseThrow().seconds() * 20;
        for (int i = 0; i < 5; i++) siege.mined(owner, worn, 9);
        for (int i = 0; i < ticks - 1; i++) {
            siege.advanceMining(1);
            if (i % 20 == 0) siege.mined(owner, worn, 1);
            assertTrue(siege.mining(owner, worn).percent() > steady);
            run(1);
        }
        assertTrue(removed.isEmpty());
        run(1);
        assertEquals(9, removed.size());
    }
}
