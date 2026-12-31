package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.client.CoreInput;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static dev.jayse.everdeep.siege.Siege.Dimension.*;
import static dev.jayse.everdeep.siege.Siege.Placement.*;
import static org.junit.jupiter.api.Assertions.*;

class CorePlacementTest {
    private final Siege siege = new Siege(ZOMBIES);
    private final List<Participant> online = List.of(
            new Participant(new UUID(1, 1), OVERWORLD, true, false, notice -> {}),
            new Participant(new UUID(1, 2), MINING, true, false, notice -> {}));
    private final Cell center = new Cell(1, 65, -30);
    private final Siege.Target site = new Siege.Target(center, new Cell(1, 64, -30));
    private final Set<Cell> blocks = new HashSet<>();

    private class Builder implements Siege.Site {
        int cores = 1;
        Cell unsupported;
        Siege.Target preview;

        Siege.Placement click(Siege.Target target, boolean shift) {
            var result = siege.placeCore(target, OVERWORLD, shift, preview, this, online);
            preview = result == PREVIEW ? target : null;
            return result;
        }

        void place() {
            assertEquals(PREVIEW, click(site, false));
            assertEquals(PLACED, click(site, true));
        }

        public boolean freeAndSupported(Cell pos) {
            return !blocks.contains(pos) && !pos.equals(unsupported);
        }

        public boolean install(List<Cell> parts) {
            if (cores == 0) return false;
            blocks.addAll(parts);
            cores--;
            return true;
        }
    }

    @Test
    void firstModelStartsWithThirtyMinutesAndFullHealth() {
        new Builder().place();
        assertEquals(32, Siege.BASE_RADIUS);
        var view = siege.view().orElseThrow();
        assertEquals(1000, view.health());
        assertEquals(36_000, view.ticksLeft());
    }

    @Test
    void twoBuildersSeeTheBoundaryButOnlyOneCanStartTheSiege() {
        var first = new Builder();
        var second = new Builder();
        var other = new Siege.Target(new Cell(10, 65, 0), new Cell(10, 64, 0));
        assertEquals(PREVIEW, first.click(site, false));
        assertEquals(PREVIEW, second.click(other, false));
        assertTrue(blocks.isEmpty());
        assertTrue(siege.view().isEmpty());
        assertEquals(PLACED, first.click(site, true));
        var announced = siege.view().orElseThrow();
        assertEquals(center, announced.center());
        assertEquals(1, announced.wave().number());
        assertEquals(ALREADY_PLACED, second.click(other, true));
        assertEquals(announced, siege.view().orElseThrow());
        assertEquals(0, first.cores);
        assertEquals(1, second.cores);
        assertEquals(9, blocks.size());
        assertTrue(blocks.contains(new Cell(0, 65, -31)));
        assertTrue(blocks.contains(new Cell(2, 65, -29)));
    }

    @Test
    void onlyTheOverworldCanHostTheCore() {
        var builder = new Builder();
        for (var dimension : List.of(MINING, NETHER, END, OTHER)) {
            assertEquals(WRONG_WORLD, siege.placeCore(site, dimension, true, site, builder, online));
        }
        assertTrue(blocks.isEmpty());
        assertTrue(siege.view().isEmpty());
        assertEquals(1, builder.cores);
    }

    @Test
    void checksTheWholeSiteAgainAtConfirmation() {
        var builder = new Builder();
        assertEquals(PREVIEW, builder.click(site, false));
        var corner = new Cell(2, 65, -31);
        blocks.add(corner);
        assertEquals(UNSUITABLE, builder.click(site, true));
        assertEquals(Set.of(corner), blocks);
        blocks.clear();
        assertEquals(PREVIEW, builder.click(site, false));
        builder.unsupported = corner;
        assertEquals(UNSUITABLE, builder.click(site, true));
        assertEquals(1, builder.cores);
        assertTrue(siege.view().isEmpty());
        builder.unsupported = null;
        assertEquals(PREVIEW, builder.click(site, false));
        builder.cores = 0;
        assertEquals(UNSUITABLE, builder.click(site, true));
        assertTrue(siege.view().isEmpty());
    }

    @Test
    void ordinaryBreakingAndMovingStayForbiddenAcrossReload() {
        new Builder().place();
        siege.advance(100, online);
        var saved = siege.view().orElseThrow();
        var loaded = new Siege(ZOMBIES, saved);
        for (var part : blocks) {
            assertFalse(loaded.canRemoveOrMove(part));
        }
        assertTrue(loaded.canRemoveOrMove(new Cell(1, 64, -30)));
        assertTrue(loaded.canRemoveOrMove(new Cell(3, 65, -30)));
        assertEquals(ALREADY_PLACED, loaded.placeCore(site, OVERWORLD, true, site, new Builder(), online));
        assertEquals(saved, loaded.view().orElseThrow());
    }

    @Test
    void holdingShiftFromTheFirstClickDoesNotConfirmPlacement() {
        var builder = new Builder();
        assertEquals(NEED_PREVIEW, builder.click(site, true));
        assertEquals(NEED_PREVIEW, builder.click(site, true));
        assertTrue(blocks.isEmpty());
        assertEquals(1, builder.cores);
    }

    @Test
    void theOppositeFaceAtTheSameCenterDoesNotConfirm() {
        var builder = new Builder();
        assertEquals(PREVIEW, builder.click(site, false));
        var otherFace = new Siege.Target(center, new Cell(1, 66, -30));
        assertEquals(NEED_PREVIEW, builder.click(otherFace, true));
        assertTrue(blocks.isEmpty());
        assertEquals(1, builder.cores);
    }

    @Test
    void aPortalCannotReplaceTheCoreThroughDirectBlockWrites() {
        var builder = new Builder();
        builder.place();
        var original = Set.copyOf(blocks);
        for (var pos : original) {
            blocks.remove(pos);
            siege.onBlockReplaced(pos, blocks::add);
        }
        siege.onBlockReplaced(new Cell(3, 65, -30), blocks::add);
        assertEquals(original, blocks);
        assertEquals(0, builder.cores);
    }

    @Test
    void pressingBothKeysInOneTickDoesNotLetTheRepeatConfirm() {
        var builder = new Builder();
        var input = new CoreInput();
        if (input.allowUse(true, false)) builder.click(site, false);
        assertNull(builder.preview);
        siege.advance(4, online);
        if (input.allowUse(true, true)) builder.click(site, true);
        assertTrue(blocks.isEmpty());
        assertEquals(1, builder.cores);
        input.release();

        assertTrue(input.allowUse(false, false));
        assertEquals(PREVIEW, builder.click(site, false));
        assertFalse(input.allowUse(true, true));
        input.release();
        assertFalse(input.allowUse(false, true));
        input.release();
        assertTrue(input.allowUse(true, true));
        assertEquals(PLACED, builder.click(site, true));
    }
}
