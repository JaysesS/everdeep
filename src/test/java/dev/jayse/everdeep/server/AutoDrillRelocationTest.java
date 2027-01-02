package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.AutoDrill;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.DrillRelocation;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.HandDrill;
import dev.jayse.everdeep.siege.ReturnPoint;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.TestDrillSite;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.OVERWORLD;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.TestWaves.finishRewards;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillRelocationTest extends TestDrillSite implements AutoDrill.Ground {
    private static final String STONE = "minecraft:cobblestone";
    private final Set<Cell> removed = new HashSet<>();

    private CompoundTag plan;

    @Override public void checkpoint(boolean revised) {
        super.checkpoint(revised);
        plan = new SiegeData(siege).save(new CompoundTag(), null);
    }

    private int layerTicks(Cell machine) {
        return siege.drillAt(machine).orElseThrow().seconds() * 20;
    }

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
        run(first, layerTicks(first) + 27);
        run(second, layerTicks(second) + 87);
        assertStock(8 + 49);
        var firstBefore = siege.drillAt(first).orElseThrow();
        var secondBefore = siege.drillAt(second).orElseThrow();
        assertFalse(firstBefore.stopped().isEmpty());
        assertTrue(firstBefore.progress() > 0 && secondBefore.progress() > 0);
        win();
        assertTrue(renew());
        assertFalse(renew());
        var high = new Cell(25, 80, -8);
        var low = new Cell(-22, 72, 19);
        assertEquals(Set.of(high, low), placed);
        assertEquals(placed, Set.copyOf(siege.installedDrills()));
        assertEquals(2, writes);
        assertMoved(high, firstBefore);
        assertMoved(low, secondBefore);
        assertStock(57);
        siege.advanceVote(siege.view().orElseThrow().ticksLeft(), team, n -> 0);
        assertTrue(siege.canStayInMine(1));
        for (var member : team) {
            var saved = new CompoundTag();
            MiningWorlds.entered(saved, 0, core);
            assertEquals(List.of(high, low), MiningWorlds.entered(saved, siege, core));
            assertTrue(MiningWorlds.entered(saved, siege, core).isEmpty());
        }
        assertEquals(core, siege.view().orElseThrow().center());
        run(high, layerTicks(high) - 1);
        assertStock(57);
        run(high, 1);
        assertStock(66);
        assertTrue(removed.contains(new Cell(25, 79, -8)));
        assertEquals(firstBefore.fuel() - 9, siege.drillAt(high).orElseThrow().fuel());

        var session = new UUID(49, 4);
        var recipient = team.getFirst();
        assertTrue(siege.openStorage(recipient, core, session));
        assertEquals(64, siege.withdraw(recipient.id(), session, 0, STONE, n -> n, team));
        assertEquals(0, siege.withdraw(recipient.id(), session, 0, STONE, n -> fail(), team));
        assertStock(2);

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
        finishRewards(siege, team);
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
        run(first, layerTicks(first) + 1);
        run(second, layerTicks(second) + 1);
        var firstBefore = siege.drillAt(first).orElseThrow();
        var secondBefore = siege.drillAt(second).orElseThrow();
        win();
        var high = new Cell(25, 80, -8);
        var low = new Cell(-22, 72, 19);
        interrupted = low;
        assertFalse(renew());
        assertEquals(Set.of(high), placed);
        assertEquals(1, writes);
        assertFalse(siege.canStayInMine(1));
        run(high, 1000);
        assertMoved(high, firstBefore);
        assertEquals(1, MiningWorlds.folderOnLoad(siege));
        siege = SiegeData.load(plan.copy(), ZOMBIES).siege();
        assertTrue(siege.expeditions().changing());
        assertEquals(exit, siege.expeditions().plannedExit());
        assertFalse(renew());
        assertEquals(1, writes);
        interrupted = null;
        assertTrue(renew());
        assertEquals(1, plans);
        assertEquals(2, writes);
        assertEquals(Set.of(high, low), placed);
        assertMoved(high, firstBefore);
        assertMoved(low, secondBefore);
        assertStock(89);
        var saved = new SiegeData(siege).save(new CompoundTag(), null);
        siege = SiegeData.load(saved, ZOMBIES).siege();
        assertFalse(renew());
        assertEquals(2, writes);
        assertMoved(high, firstBefore);
        assertMoved(low, secondBefore);
    }

    @Test
    void drillLocationsAreSentOnceEvenIfThePlayerDiesAndRespawns() {
        install(first, GearRarity.COMMON);
        win();
        assertTrue(renew());
        var saved = new CompoundTag();
        var kept = new CompoundTag();
        kept.putInt("other", 17);
        saved.put(Player.PERSISTED_NBT_TAG, kept);
        assertEquals(siege.installedDrills(), MiningWorlds.entered(saved, siege, core));
        var clone = new CompoundTag();
        clone.put(Player.PERSISTED_NBT_TAG, saved.getCompound(Player.PERSISTED_NBT_TAG).copy());
        assertTrue(MiningWorlds.entered(clone, siege, core).isEmpty());
        assertEquals(17, clone.getCompound(Player.PERSISTED_NBT_TAG).getInt("other"));
        siege.restoreExpeditions(new Expeditions(2, 2, exit, Map.of()));
        assertEquals(siege.installedDrills(), MiningWorlds.entered(clone, siege, core));
        assertTrue(MiningWorlds.entered(clone, siege, core).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyTheMissingDrillMovesWhenTheSavedPositionBecomesUnusable(boolean borderMoved) {
        install(first, GearRarity.EPIC);
        install(second, GearRarity.COMMON);
        var firstBefore = siege.drillAt(first).orElseThrow();
        var secondBefore = siege.drillAt(second).orElseThrow();
        win();
        var high = new Cell(25, 80, -8);
        interrupted = new Cell(-22, 72, 19);
        assertFalse(renew());
        assertEquals(Set.of(high), placed);
        siege = SiegeData.load(plan.copy(), ZOMBIES).siege();
        if (borderMoved) bounds = new DrillRelocation.Bounds(-16, 100, -100, 100);
        else supported = (x, z) -> x != -22 || z != 19;
        interrupted = null;
        for (int i = 0; i < 3 && siege.expeditions().changing(); i++) renew();
        assertFalse(siege.expeditions().changing());
        assertEquals(2, plans);
        var replacement = new Cell(borderMoved ? -16 : -23, 72, 19);
        assertEquals(Set.of(high, replacement), placed);
        assertEquals(2, writes);
        siege = SiegeData.load(plan.copy(), ZOMBIES).siege();
        assertTrue(renew());
        assertEquals(2, plans);
        assertEquals(2, writes);
        assertEquals(placed, Set.copyOf(siege.installedDrills()));
        assertMoved(high, firstBefore);
        assertMoved(replacement, secondBefore);
    }

    @Test
    void aRevisedPlanWaitsForAllChunksAndRestartsBetweenInstallations() {
        install(first, GearRarity.RARE);
        install(second, GearRarity.COMMON);
        win();
        interrupted = new Cell(-22, 72, 19);
        assertFalse(renew());
        var old = new Cell(25, 80, -8);
        assertEquals(Set.of(old), placed);
        bounds = new DrillRelocation.Bounds(-100, 16, -100, 100);
        assertFalse(renew());
        assertTrue(placed.isEmpty());
        assertFalse(renew());
        assertTrue(placed.isEmpty());
        assertEquals(1, plans);
        siege = SiegeData.load(plan.copy(), ZOMBIES).siege();
        var waiting = interrupted;
        interrupted = null;
        assertFalse(renew());
        assertEquals(Set.of(waiting), placed);
        assertEquals(2, plans);
        var moved = new Cell(16, 80, -8);
        assertEquals(List.of(moved, waiting), siege.installedDrills());
        siege = SiegeData.load(plan.copy(), ZOMBIES).siege();
        interrupted = waiting;
        assertFalse(renew());
        assertEquals(Set.of(moved, waiting), placed);
        assertEquals(2, plans);
        interrupted = null;
        assertTrue(renew());
        assertEquals(Set.of(moved, waiting), placed);
        assertEquals(2, plans);
        assertEquals(3, writes);
        assertTrue(siege.drillAt(old).isEmpty());
        assertEquals(GearRarity.RARE, siege.drillAt(moved).orElseThrow().rarity());
        assertEquals(GearRarity.COMMON, siege.drillAt(waiting).orElseThrow().rarity());
    }

    @Test
    void unplannedFormatTwelveVictoryStillMovesDrillsAfterRestart() {
        install(first, GearRarity.COMMON);
        run(first, layerTicks(first));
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
