package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.DrillRelocation;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.MiningPortals;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillRelocationTest implements AutoDrill.Ground, DrillRelocation.Site {
    private static final String STONE = "minecraft:cobblestone";
    private final Cell core = new Cell(-4, 70, 10);
    private final Cell exit = new Cell(0, 100, 0);
    private final Cell first = new Cell(25, 30, -8);
    private final Cell second = new Cell(-22, 18, 19);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final List<Participant> team = List.of(
            new Participant(new UUID(49, 1), OVERWORLD, true, false, left::add),
            new Participant(new UUID(49, 2), OVERWORLD, true, false, right::add));
    private final Wave wave = new Wave(1, 2, List.of(new Wave.Group(Wave.Enemy.ZOMBIE, 1, Wave.From.NORTH)));
    private Siege siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
    private final Set<Cell> removed = new HashSet<>();

    @Override public AutoDrill.Target target(Cell part) {
        if (part.equals(new Cell(25, 29, -8))) return AutoDrill.Surface.BARRIER;
        return new AutoDrill.Rock(1.5f, HandDrill.Level.IRON);
    }

    @Override public Optional<Map<String, Integer>> mine(Cell part, HandDrill.Level tool) {
        assertTrue(removed.add(part));
        return Optional.of(Map.of(STONE, 1));
    }

    private void run(Cell machine, int ticks) {
        for (int i = 0; i < ticks; i++) siege.runDrill(machine, this, team);
    }

    private void install(Cell pos, GearRarity rarity) {
        assertTrue(siege.installDrill(MINING, pos, rarity, () -> true));
        assertEquals(2, siege.fuelDrill(pos, 2));
    }

    private void win() {
        long battle = siege.battleId();
        assertTrue(siege.advance(wave.preparationTicks(), team));
        var enemy = new UUID(49, 3);
        assertTrue(siege.deploy(group -> enemy));
        assertTrue(siege.enemyDied(enemy, team));
        assertEquals(Siege.Outcome.VICTORY, siege.finishBattle(team));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(battle, team, part -> fail(), center -> fail()));
        assertTrue(siege.expeditions().changing());
    }

    @Test
    void thePortalPairAloneCannotOpenTheMineWhileADrillIsStillMissing() {
        install(first, GearRarity.COMMON);
        run(first, 220);
        var before = siege.drillAt(first);
        win();
        assertFalse(siege.renewMine(Set.of(), List.of(), next -> MiningRecoveryTest.readyPlatform(exit)));
        run(first, 10_000);
        assertEquals(before, siege.drillAt(first));
        assertTrue(siege.expeditions().changing());
        assertTrue(removed.isEmpty());
    }

    private final Set<Cell> placed = new HashSet<>();
    private CompoundTag plan;
    private Cell interrupted;
    private int writes;
    private BiPredicate<Integer, Integer> supported = (x, z) -> true;
    private boolean loading;
    private int inspected;

    private DrillRelocation.Bounds bounds = new DrillRelocation.Bounds(-100, 100, -100, 100);

    @Override public DrillRelocation.Bounds bounds() { return bounds; }

    @Override public DrillRelocation.Surface surface(int x, int z) {
        inspected++;
        if (loading) return DrillRelocation.Surface.LOADING;
        if (!supported.test(x, z)) return DrillRelocation.Surface.BLOCKED;
        var top = new Cell(x, x < 0 ? 72 : 80, z);
        if (placed.contains(top)) top = new Cell(x, top.y() + 1, z);
        return new DrillRelocation.Surface(top, false);
    }

    @Override public void checkpoint() {
        assertNull(plan);
        assertTrue(placed.isEmpty());
        plan = new SiegeData(siege).save(new CompoundTag(), null);
    }

    @Override public boolean ensureDrill(Cell target) {
        assertNotNull(plan);
        if (target.equals(interrupted)) return false;
        if (placed.add(target)) writes++;
        return true;
    }

    private boolean renew() {
        return siege.renewMine(Set.of(), List.of(), next -> {
            var gate = siege.expeditions().planPlatform(() -> exit, () -> {});
            var portals = MiningRecoveryTest.readyPlatform(gate);
            return new MiningPortals.Platform(gate, portals.site(), this);
        });
    }

    private void assertStock(long count) {
        var expected = Map.of(STONE, BigInteger.valueOf(count));
        assertEquals(expected, siege.view().orElseThrow().assets().stock());
        assertEquals(expected, left.getLast().view().assets().stock());
        assertEquals(expected, right.getLast().view().assets().stock());
    }

    private void assertMoved(Cell destination, AutoDrill.State before) {
        var drill = siege.drillAt(destination).orElseThrow();
        assertEquals(before.rarity(), drill.rarity());
        assertEquals(before.fuel(), drill.fuel());
        assertEquals(0, drill.depth());
        assertEquals(0, drill.progress());
        assertEquals(0, drill.duration());
        assertEquals(0, drill.next());
        assertTrue(drill.stopped().isEmpty());
    }

    @Test
    void scenario49BothDrillsStartFreshAfterVictoryAndNeitherSurvivesDefeat() {
        install(first, GearRarity.COMMON);
        install(second, GearRarity.RARE);
        run(first, 1_227);
        run(second, 987);
        assertStock(8 + 49);
        var a = siege.drillAt(first).orElseThrow();
        var b = siege.drillAt(second).orElseThrow();
        assertFalse(a.stopped().isEmpty());
        assertTrue(a.progress() > 0 && b.progress() > 0);
        win();
        assertTrue(renew());
        assertFalse(renew());
        var high = new Cell(25, 80, -8);
        var low = new Cell(-22, 72, 19);
        assertEquals(Set.of(high, low), placed);
        assertEquals(placed, Set.copyOf(siege.installedDrills()));
        assertEquals(2, writes);
        assertMoved(high, a);
        assertMoved(low, b);
        assertStock(57);
        siege.advanceVote(1200, team, n -> 0);
        assertTrue(siege.canStayInMine(1));
        for (var member : team) {
            var saved = new CompoundTag();
            MiningWorlds.entered(saved, 0, core);
            assertEquals(List.of(high, low), MiningWorlds.entered(saved, siege, core));
            assertTrue(MiningWorlds.entered(saved, siege, core).isEmpty());
        }
        assertEquals(core, siege.view().orElseThrow().center());
        run(high, 1199);
        assertStock(57);
        run(high, 1);
        assertStock(66);
        assertTrue(removed.contains(new Cell(25, 79, -8)));
        assertEquals(a.fuel() - 9, siege.drillAt(high).orElseThrow().fuel());

        assertTrue(siege.advance(siege.view().orElseThrow().ticksLeft(), team));
        team.forEach(player -> assertTrue(siege.defenderDied(player)));
        assertEquals(Siege.Outcome.DEFEAT, siege.finishBattle(team));
        assertEquals(Siege.Outcome.UNDECIDED, siege.finishBattle(team));
        assertTrue(siege.installedDrills().isEmpty());
        assertTrue(siege.view().isEmpty());
        placed.clear();
        assertTrue(renew());
        assertFalse(renew());
        assertTrue(placed.isEmpty());
        assertEquals(2, writes);
        for (var player : team) {
            assertTrue(siege.returnAfterDefeat(player.id(), null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> null, p -> true));
        }
        var site = new Siege.Target(core, new Cell(-4, 69, 10));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(site, OVERWORLD, true, site, new Siege.Site() {
            public boolean freeAndSupported(Cell part) { return true; }
            public boolean install(List<Cell> parts) { return true; }
        }, team));
        assertTrue(siege.installedDrills().isEmpty());
        assertTrue(left.getLast().view().assets().stock().isEmpty());
        assertTrue(right.getLast().view().assets().stock().isEmpty());
    }

    @Test
    void interruptedInstallationUsesTheSamePlanEvenWhenTheFirstBlockChangedTheHeightmap() {
        install(first, GearRarity.EPIC);
        install(second, GearRarity.COMMON);
        run(first, 801);
        run(second, 1500);
        var a = siege.drillAt(first).orElseThrow();
        var b = siege.drillAt(second).orElseThrow();
        win();
        var high = new Cell(25, 80, -8);
        var low = new Cell(-22, 72, 19);
        interrupted = low;
        assertFalse(renew());
        assertEquals(Set.of(high), placed);
        assertEquals(1, writes);
        assertFalse(siege.canStayInMine(1));
        run(high, 1000);
        assertMoved(high, a);
        assertEquals(1, MiningWorlds.folderOnLoad(siege));
        siege = SiegeData.load(plan.copy(), ZOMBIES).siege();
        assertTrue(siege.expeditions().changing());
        assertEquals(exit, siege.expeditions().plannedExit());
        assertFalse(renew());
        assertEquals(1, writes);
        interrupted = null;
        assertTrue(renew());
        assertEquals(2, writes);
        assertEquals(Set.of(high, low), placed);
        assertMoved(high, a);
        assertMoved(low, b);
        assertStock(89);
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertFalse(renew());
        assertEquals(2, writes);
        assertMoved(high, a);
        assertMoved(low, b);
    }

    @Test
    void aShaftTouchingTheEndPortalMovesToTheNearestClearColumn() {
        var near = new Cell(9, 30, 0);
        install(near, GearRarity.RARE);
        win();
        assertTrue(renew());
        assertEquals(Set.of(new Cell(11, 80, 0)), placed);
    }

    @Test
    void anUnsupportedDrillDoesNotDisplaceAValidOriginalOrHitItsShaft() {
        var unsupported = new Cell(24, 5, -8);
        install(unsupported, GearRarity.COMMON);
        install(first, GearRarity.RARE);
        supported = (x, z) -> x != 24 || z != -8;
        win();
        assertTrue(renew());
        assertEquals(Set.of(new Cell(25, 80, -8), new Cell(21, 80, -8)), placed);
        assertEquals(GearRarity.RARE, siege.drillAt(new Cell(25, 80, -8)).orElseThrow().rarity());
    }

    @Test
    void equalColumnsAtDifferentDepthsDoNotMergeFuelOrDevices() {
        var lower = new Cell(first.x(), 0, first.z());
        install(first, GearRarity.COMMON);
        assertTrue(siege.installDrill(MINING, lower, GearRarity.LEGENDARY, () -> true));
        win();
        assertTrue(renew());
        assertEquals(Set.of(new Cell(25, 80, -8), new Cell(19, 80, -8)), placed);
        assertEquals(2L * AutoDrill.BLOCKS_PER_COAL, siege.drillAt(new Cell(25, 80, -8)).orElseThrow().fuel());
        assertEquals(0, siege.drillAt(new Cell(19, 80, -8)).orElseThrow().fuel());
    }

    @Test
    void waitForTheNearestColumnByHorizontalDistance() {
        install(first, GearRarity.COMMON);
        win();
        loading = true;
        assertFalse(renew());
        assertNull(plan);
        assertEquals(0, writes);
        loading = false;
        supported = (x, z) -> x == 22 && z == -11 || x == 29 && z == -8;
        assertTrue(renew());
        assertEquals(Set.of(new Cell(29, 80, -8)), placed);
    }

    @Test
    void aWideUnsupportedAreaIsSearchedOverSeveralTicksWithoutCuttingOffTheNearestSolution() {
        install(first, GearRarity.COMMON);
        win();
        supported = (x, z) -> z == -8 && x == 45;
        assertFalse(renew());
        assertNull(plan);
        assertTrue(inspected > 0 && inspected <= 256);
        for (int i = 0; i < 10 && siege.expeditions().changing(); i++) renew();
        assertFalse(siege.expeditions().changing());
        assertEquals(Set.of(new Cell(45, 80, -8)), placed);
    }

    @Test
    void removingABlockFromTheRetiredWorldCannotCancelAnAnnouncedTransfer() {
        install(first, GearRarity.RARE);
        install(second, GearRarity.COMMON);
        win();
        loading = true;
        assertFalse(renew());
        assertFalse(siege.removeDrill(first));
        assertEquals(0, siege.fuelDrill(second, 2));
        assertTrue(siege.dismantleDrill(second, () -> fail()).isEmpty());
        loading = false;
        assertTrue(renew());
        assertEquals(2, placed.size());
    }

    @Test
    void aBorderChangeWhileWaitingCannotInstallOutsideTheNewWorld() {
        install(first, GearRarity.COMMON);
        win();
        bounds = new DrillRelocation.Bounds(-16, 16, -16, 16);
        loading = true;
        assertFalse(renew());
        bounds = new DrillRelocation.Bounds(-12, 12, -12, 12);
        loading = false;
        assertTrue(renew());
        assertEquals(Set.of(new Cell(12, 80, -8)), placed);
    }

    @Test
    void unplannedFormatTwelveVictoryStillMovesDrillsAfterRestart() {
        install(first, GearRarity.COMMON);
        run(first, 1200);
        var before = siege.drillAt(first).orElseThrow();
        win();
        var legacy = new SiegeData(siege).save(new CompoundTag(), null);
        legacy.putInt("format", 12);
        legacy.remove("miningDrillsPlanned");
        siege = SiegeData.load(legacy, ZOMBIES).siege();
        assertTrue(renew());
        assertMoved(new Cell(25, 80, -8), before);
        assertStock(8);
    }
}
