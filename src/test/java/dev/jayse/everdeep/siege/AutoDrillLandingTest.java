package dev.jayse.everdeep.siege;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static dev.jayse.everdeep.siege.Siege.Dimension.MINING;
import static org.junit.jupiter.api.Assertions.*;

class AutoDrillLandingTest extends TestDrillSite {
    @Test
    void whenTheClosestReplacementBlocksBothEndsChooseTheClosestCompatiblePair() {
        install(new Cell(-17, 30, 2), GearRarity.RARE);
        install(new Cell(-17, 18, 7), GearRarity.COMMON);
        bounds = new DrillRelocation.Bounds(-16, 15, -16, 15);
        supported = (x, z) -> x == -16 && (z == 0 || z == 2 || z == 4);
        win();
        finishTransfer(12);
        var north = new Cell(-16, 72, 0);
        var south = new Cell(-16, 72, 4);
        assertEquals(Set.of(north, south), placed);
        assertEquals(GearRarity.RARE, siege.drillAt(north).orElseThrow().rarity());
        assertEquals(GearRarity.COMMON, siege.drillAt(south).orElseThrow().rarity());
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
        var nearFirst = new Cell(-21, 72, 16);
        var nearSecond = new Cell(-21, 72, 20);
        assertEquals(Set.of(nearFirst, nearSecond), placed);
        assertEquals(2, plans);
        assertEquals(3, writes);
        assertEquals(GearRarity.RARE, siege.drillAt(nearFirst).orElseThrow().rarity());
        assertEquals(GearRarity.COMMON, siege.drillAt(nearSecond).orElseThrow().rarity());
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
