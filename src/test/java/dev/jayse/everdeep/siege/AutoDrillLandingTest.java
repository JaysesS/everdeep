package dev.jayse.everdeep.siege;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillLandingTest extends TestDrillSite {
    private enum Visit { IN_WORLD, CONNECTED, RETURNED, OBSERVER, PRIOR_DEFEAT }

    @ParameterizedTest
    @EnumSource(Visit.class)
    void returnFromAnOccupiedMineMustNotReuseTheTerrainFromBeforeTheInterruption(Visit visit) {
        var guest = new UUID(49, 20);
        if (visit == Visit.PRIOR_DEFEAT) {
            siege = new Siege(TestWaves.ZOMBIES, siege.view().orElseThrow(), 2, new Siege.History(1, 0), Set.of(guest));
        }
        install(first, GearRarity.COMMON);
        var usable = new HashSet<>(Set.of(45));
        supported = (x, z) -> usable.contains(x) && z == -8;
        win(() -> {
            if (visit == Visit.OBSERVER) assertTrue(siege.defenderDied(team.getFirst()));
        });
        assertFalse(renew());
        var connection = new Expeditions.Connection() {
            public Siege.Dimension dimension() { return MINING; }
            public boolean dead() { return false; }
            public boolean removed() { return false; }
            public void bind(Siege.Dimension target) { fail(); }
        };
        usable.add(25);
        var id = team.getFirst().id();
        switch (visit) {
            case IN_WORLD -> assertFalse(siege.renewMine(Set.of(id), List.of(), next -> fail()));
            case CONNECTED -> assertFalse(siege.renewMine(Set.of(), List.of(connection), next -> fail()));
            case RETURNED -> assertTrue(siege.leaveMine(id, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                    gate -> fail(), p -> true));
            case OBSERVER -> assertTrue(siege.revive(id, core, p -> new ReturnPoint.Landing(true, 0, true, false),
                    gate -> fail(), p -> true));
            case PRIOR_DEFEAT -> assertTrue(siege.returnAfterDefeat(guest, null, core,
                    p -> new ReturnPoint.Landing(true, 0, true, false), () -> fail(), p -> true));
        }
        assertTrue(placed.isEmpty());
        finishTransfer(12);
        assertEquals(Set.of(new Cell(25, 80, -8)), placed);
        assertEquals(1, writes);
    }

    private void startLargeTransfer() {
        bounds = new DrillRelocation.Bounds(-100, 1000, -100, 100);
        for (int i = 0; i < 257; i++) install(new Cell(2 * i, 30, -10), GearRarity.COMMON);
        win();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 256})
    void repeatedNotificationsOfUnchangedSurfacesCannotStarveAFullBatch(int notices) {
        startLargeTransfer();
        for (int i = 0; i < 10 && siege.expeditions().changing(); i++) {
            int before = inspected;
            for (int n = 0; n < notices; n++) terrainChanged(2 * n, -10);
            renew();
            assertTrue(inspected - before <= 256);
        }
        assertFalse(siege.expeditions().changing());
        assertEquals(257, placed.size());
        assertEquals(1, plans);
    }

    @ParameterizedTest
    @ValueSource(ints = {25, 26})
    void restoredGroundBehindTheSearchFrontierBeatsADistantReplacement(int recovered) {
        install(first, GearRarity.COMMON);
        supported = (x, z) -> x == 45 && z == -8;
        win();
        assertFalse(renew());
        supported = (x, z) -> (x == recovered || x == 45) && z == -8;
        finishTransfer(12);
        assertEquals(Set.of(new Cell(recovered, 80, -8)), placed);
        assertEquals(1, plans);
        assertEquals(1, writes);
    }

    @Test
    void aChangeInTheFirstBatchCannotMoveTheOriginForTheSecondSearch() {
        bounds = new DrillRelocation.Bounds(-100, 1000, -100, 100);
        for (int i = 0; i < 255; i++) install(new Cell(100 + 2 * i, 30, -10), GearRarity.COMMON);
        install(first, GearRarity.COMMON);
        install(second, GearRarity.COMMON);
        supported = (x, z) -> x >= 100 && z == -10 || x == -23 && z == 19
                || (x == 23 || x == 24 || x == 26) && z == -8;
        win();
        for (int i = 0; i < 3; i++) assertFalse(renew());
        assertEquals(0, plans);
        supported = (x, z) -> x >= 100 && z == -10 || x == -23 && z == 19 || (x == 23 || x == 26) && z == -8;
        finishTransfer(10);
        assertEquals(new Cell(26, 80, -8), siege.installedDrills().get(255));
        assertEquals(1, plans);
        assertEquals(257, writes);
    }

    private boolean refuseRemoval;

    @Override public boolean clearDrill(Cell target) {
        return !refuseRemoval && super.clearDrill(target);
    }

    private void startOverThreeSupports(boolean afterSave) {
        install(new Cell(-16, 30, 2), GearRarity.RARE);
        install(new Cell(-16, 18, 8), GearRarity.COMMON);
        bounds = new DrillRelocation.Bounds(-16, 15, -16, 15);
        win();
        if (afterSave) {
            interrupted = new Cell(-16, 72, 8);
            assertFalse(renew());
            assertEquals(Set.of(new Cell(-16, 72, 2)), placed);
            interrupted = null;
        }
        supported = (x, z) -> x == -16 && (z == 0 || z == 2 || z == 4);
    }

    @Test
    void refusedRemovalOfAnUnsupportedNeighborInvalidatesTheCurrentSearch() {
        install(first, GearRarity.COMMON);
        install(second, GearRarity.COMMON);
        win();
        interrupted = new Cell(25, 80, -8);
        assertFalse(renew());
        var low = new Cell(-22, 72, 19);
        assertEquals(Set.of(low), placed);
        interrupted = null;
        supported = (x, z) -> x == 35 && z == -8 || x == -22 && z == 19;
        assertFalse(renew());
        supported = (x, z) -> x == 35 && z == -8;
        refuseRemoval = true;
        assertFalse(renew());
        assertEquals(Set.of(low), placed);
        refuseRemoval = false;
        supported = (x, z) -> x == 35 && z == -8 || x == -22 && z == 19;
        assertFalse(renew());
        assertEquals(1, plans);
        supported = (x, z) -> (x == 26 || x == 35) && z == -8 || x == -22 && z == 19;
        finishTransfer(10);
        assertEquals(Set.of(new Cell(26, 80, -8), low), placed);
        assertEquals(2, plans);
        assertEquals(2, writes);
    }

    @Test
    void afterAFailedRemovalCheckTheNewSupportAgainBeforeMovingEitherDrill() {
        startOverThreeSupports(true);
        refuseRemoval = true;
        for (int tick = 0; tick < 12; tick++) assertFalse(renew());
        assertEquals(1, plans);
        assertEquals(Set.of(new Cell(-16, 72, 2)), placed);
        refuseRemoval = false;
        supported = (x, z) -> x == -16 && (z == 2 || z == 6);
        finishTransfer(16);
        assertPair(new Cell(-16, 72, 2), new Cell(-16, 72, 6));
        assertEquals(2, plans);
        assertEquals(2, writes);
    }

    @Test
    void aLargePlanChecksAtMost256ColumnsPerTick() {
        startLargeTransfer();
        finishTransfer(6);
        assertEquals(257, placed.size());
        assertEquals(1, plans);
        assertEquals(257, writes);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aCentralPositionIsUnsuitableIfItWouldLockTheOnlyTwoCompatibleColumns(boolean afterSave) {
        startOverThreeSupports(afterSave);
        finishTransfer(32);
        assertPair(new Cell(-16, 72, 0), new Cell(-16, 72, 4));
        assertEquals(afterSave ? 2 : 1, plans);
        assertEquals(afterSave ? 3 : 2, writes);
    }

    private boolean northernChunkOnly;

    @Override public DrillRelocation.Surface surface(int x, int z) {
        if (northernChunkOnly && z >= 0) return DrillRelocation.Unavailable.LOADING;
        return super.surface(x, z);
    }

    @Test
    void backtrackingMustNotCommitAnOriginalThatLostSupportDuringTheSearch() {
        install(new Cell(-17, 30, -4), GearRarity.RARE);
        install(new Cell(-17, 18, 2), GearRarity.COMMON);
        install(new Cell(-16, 40, 4), GearRarity.LEGENDARY);
        bounds = new DrillRelocation.Bounds(-16, 15, -16, 15);
        supported = (x, z) -> x == -16 && Set.of(-8, -5, -2, 2, 4).contains(z);
        win();
        assertFalse(renew());
        assertEquals(0, plans);
        supported = (x, z) -> x == -16 && Set.of(-8, -2, 2).contains(z);
        finishTransfer(30);
        assertEquals(List.of(new Cell(-16, 72, -2), new Cell(-16, 72, 2), new Cell(-16, 72, -8)),
                siege.installedDrills());
        assertEquals(1, plans);
        assertEquals(3, writes);
    }

    @Test
    void noPlanIsRecordedWithAStaleOriginalAfterTheOtherChunkLoads() {
        install(new Cell(-16, 30, -10), GearRarity.RARE);
        install(new Cell(-15, 18, 2), GearRarity.COMMON);
        bounds = new DrillRelocation.Bounds(-16, 15, -16, 15);
        supported = (x, z) -> x == -16 && (z == -10 || z == 0 || z == 2 || z == 4);
        win();
        northernChunkOnly = true;
        assertFalse(renew());
        assertEquals(0, plans);
        northernChunkOnly = false;
        supported = (x, z) -> x == -16 && (z == 0 || z == 2 || z == 4);
        finishTransfer(12);
        assertPair(new Cell(-16, 72, 0), new Cell(-16, 72, 4));
        assertEquals(1, plans);
        assertEquals(2, writes);
    }

    @Test
    void aRecoveredSupportInvalidatesTheSearchEvenWhenAnotherDrillIsWaiting() {
        install(first, GearRarity.RARE);
        install(second, GearRarity.COMMON);
        var low = new Cell(-22, 72, 19);
        win();
        interrupted = low;
        assertFalse(renew());
        interrupted = null;
        supported = (x, z) -> x == 45 && z == -8 || x == -22 && z == 19;
        assertFalse(renew());
        interrupted = low;
        supported = (x, z) -> true;
        assertFalse(renew());
        interrupted = null;
        supported = (x, z) -> (x == 24 || x == 45) && z == -8 || x == -22 && z == 19;
        finishTransfer(12);
        assertPair(new Cell(24, 80, -8), low);
        assertEquals(2, plans);
    }

    private void assertPair(Cell rare, Cell common) {
        assertEquals(Set.of(rare, common), placed);
        assertEquals(GearRarity.RARE, siege.drillAt(rare).orElseThrow().rarity());
        assertEquals(GearRarity.COMMON, siege.drillAt(common).orElseThrow().rarity());
    }

    @Test
    void whenTheClosestReplacementBlocksBothEndsChooseTheClosestCompatiblePair() {
        install(new Cell(-17, 30, 2), GearRarity.RARE);
        install(new Cell(-17, 18, 7), GearRarity.COMMON);
        bounds = new DrillRelocation.Bounds(-16, 15, -16, 15);
        supported = (x, z) -> x == -16 && (z == 0 || z == 2 || z == 4);
        win();
        finishTransfer(12);
        assertPair(new Cell(-16, 72, 0), new Cell(-16, 72, 4));
        assertEquals(1, plans);
        assertEquals(2, writes);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aLateChunkCannotForceAnEarlyChoiceThatLeavesNoRoomForItsDrill(boolean shrinkBorder) {
        install(new Cell(-17, 30, -2), GearRarity.RARE);
        install(new Cell(-17, 18, 3), GearRarity.COMMON);
        win();
        interrupted = new Cell(-17, 72, 3);
        assertFalse(renew());
        assertEquals(Set.of(new Cell(-17, 72, -2)), placed);
        if (shrinkBorder) bounds = new DrillRelocation.Bounds(-16, 15, -16, 15);
        supported = (x, z) -> x == -16 && (z == 0 || z == 4) || x == -13 && z == 3;
        assertFalse(renew());
        interrupted = null;
        finishTransfer(10);
        assertEquals(Set.of(new Cell(-16, 72, 0), new Cell(-16, 72, 4)), placed);
        assertEquals(2, plans);
        assertEquals(3, writes);
    }

    @Test
    void anExhaustedSearchReleasesAnOriginalThatLostSupportBeforeThePlanWasSaved() {
        install(first, GearRarity.RARE);
        install(second, GearRarity.COMMON);
        bounds = new DrillRelocation.Bounds(-10, 30, -10, 10);
        supported = (x, z) -> x == 25 && z == -8;
        win();
        assertFalse(renew());
        assertEquals(0, plans);
        supported = (x, z) -> x == 25 && (z == -10 || z == -6);
        finishTransfer(12);
        assertEquals(Set.of(new Cell(25, 80, -10), new Cell(25, 80, -6)), placed);
        assertEquals(1, plans);
        assertEquals(2, writes);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aLateChunkCannotKeepReservingAnInvalidSiteDuringAnotherDrillsSearch(boolean late) {
        install(first, GearRarity.RARE);
        install(second, GearRarity.COMMON);
        supported = (x, z) -> x == 25 && z == -8 || x == -22 && z == 19 || x == -21 && (z == 16 || z == 20);
        win();
        interrupted = new Cell(-22, 72, 19);
        assertFalse(renew());
        assertEquals(Set.of(new Cell(25, 80, -8)), placed);
        bounds = new DrillRelocation.Bounds(-21, 20, -21, 20);
        if (!late) interrupted = null;
        assertFalse(renew());
        interrupted = null;
        finishTransfer(20);
        assertPair(new Cell(-21, 72, 16), new Cell(-21, 72, 20));
        assertEquals(2, plans);
        assertEquals(3, writes);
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void equalColumnsAtDifferentDepthsDoNotMergeFuelOrDevices(boolean refused) {
        var lower = new Cell(first.x(), 0, first.z());
        install(first, GearRarity.COMMON);
        assertTrue(siege.installDrill(MINING, lower, GearRarity.LEGENDARY, () -> true));
        if (refused) assertTrue(siege.dismantleDrill(first, () -> false).isEmpty());
        win();
        assertTrue(renew());
        assertEquals(Set.of(new Cell(25, 80, -8), new Cell(19, 80, -8)), placed);
        assertEquals(GearRarity.COMMON, siege.drillAt(new Cell(25, 80, -8)).orElseThrow().rarity());
        assertEquals(GearRarity.LEGENDARY, siege.drillAt(new Cell(19, 80, -8)).orElseThrow().rarity());
        assertEquals(2L * AutoDrill.BLOCKS_PER_COAL, siege.drillAt(new Cell(25, 80, -8)).orElseThrow().fuel());
        assertEquals(0, siege.drillAt(new Cell(19, 80, -8)).orElseThrow().fuel());
    }

    @Test
    void removalCallbacksCannotChangeTheReservationUntilDismantlingSucceeds() {
        install(first, GearRarity.COMMON);
        install(second, GearRarity.RARE);
        var before = siege.drillAt(first);
        assertThrows(IllegalStateException.class, () -> siege.dismantleDrill(first, () -> {
            assertFalse(siege.removeDrill(first));
            assertTrue(siege.dismantleDrill(first, () -> fail()).isEmpty());
            assertEquals(0, siege.fuelDrill(first, 1));
            assertFalse(siege.runDrill(first, null, team));
            throw new IllegalStateException("interrupted");
        }));
        assertEquals(List.of(first, second), siege.installedDrills());
        assertEquals(before, siege.drillAt(first));
        var packed = siege.dismantleDrill(first, () -> {
            assertFalse(siege.removeDrill(first));
            return true;
        }).orElseThrow();
        assertEquals(before.orElseThrow().fuel(), packed.fuel());
        assertEquals(List.of(second), siege.installedDrills());
        assertFalse(siege.removeDrill(first));
    }

    @Test
    void waitForTheNearestColumnByHorizontalDistance() {
        install(first, GearRarity.COMMON);
        win();
        loading = true;
        assertFalse(renew());
        assertEquals(0, plans);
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
        assertEquals(0, plans);
        assertTrue(inspected > 0 && inspected <= 256);
        finishTransfer(10);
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

    private void finishTransfer(int limit) {
        for (int tick = 0; tick < limit && siege.expeditions().changing(); tick++) {
            int before = inspected;
            renew();
            assertTrue(inspected - before <= 256);
        }
        assertFalse(siege.expeditions().changing());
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
}
