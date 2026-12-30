package dev.jayse.everdeep.siege;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Siege.Placement.*;
import static org.junit.jupiter.api.Assertions.*;

class CorePlacementTest {
    private final Siege siege = new Siege();
    private final Cell center = new Cell(1, 65, -30);
    private final Set<Cell> blocks = new HashSet<>();

    private class Builder implements Siege.Site {
        int cores = 1;
        Cell unsupported;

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
    void twoBuildersSeeTheBoundaryButOnlyOneCanStartTheSiege() {
        var first = new Builder();
        var second = new Builder();
        var other = new Cell(10, 65, 0);
        assertEquals(PREVIEW, siege.placeCore(center, "minecraft:overworld", false, first));
        assertEquals(PREVIEW, siege.placeCore(other, "minecraft:overworld", false, second));
        assertEquals(32, Siege.BASE_RADIUS);
        assertTrue(blocks.isEmpty());
        assertTrue(siege.view().isEmpty());
        assertEquals(PLACED, siege.placeCore(center, "minecraft:overworld", true, first));
        var announced = siege.view().orElseThrow();
        assertEquals(new Siege.View(center, 1000, 1, 36_000), announced);
        assertEquals(ALREADY_PLACED, siege.placeCore(other, "minecraft:overworld", true, second));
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
        for (String world : List.of("everdeep:mining", "minecraft:the_nether", "minecraft:the_end")) {
            assertEquals(WRONG_WORLD, siege.placeCore(center, world, true, builder));
        }
        assertTrue(blocks.isEmpty());
        assertTrue(siege.view().isEmpty());
        assertEquals(1, builder.cores);
    }

    @Test
    void checksTheWholeSiteAgainAtConfirmation() {
        var builder = new Builder();
        assertEquals(PREVIEW, siege.placeCore(center, "minecraft:overworld", false, builder));
        var corner = new Cell(2, 65, -31);
        blocks.add(corner);
        assertEquals(UNSUITABLE, siege.placeCore(center, "minecraft:overworld", true, builder));
        assertEquals(Set.of(corner), blocks);
        blocks.clear();
        builder.unsupported = corner;
        assertEquals(UNSUITABLE, siege.placeCore(center, "minecraft:overworld", true, builder));
        assertEquals(1, builder.cores);
        assertTrue(siege.view().isEmpty());
        builder.unsupported = null;
        builder.cores = 0;
        assertEquals(UNSUITABLE, siege.placeCore(center, "minecraft:overworld", true, builder));
        assertTrue(siege.view().isEmpty());
    }

    @Test
    void ordinaryBreakingAndMovingStayForbiddenAcrossReload() {
        var builder = new Builder();
        siege.placeCore(center, "minecraft:overworld", true, builder);
        siege.advance(100);
        var loaded = new Siege(siege.view().orElseThrow());
        for (var part : blocks) {
            assertFalse(loaded.canRemoveOrMove(part));
        }
        assertTrue(loaded.canRemoveOrMove(new Cell(1, 64, -30)));
        assertTrue(loaded.canRemoveOrMove(new Cell(3, 65, -30)));
        assertEquals(ALREADY_PLACED, loaded.placeCore(new Cell(5, 65, 0), "minecraft:overworld", true, new Builder()));
        assertEquals(new Siege.View(center, 1000, 1, 35_900), loaded.view().orElseThrow());
    }
}
