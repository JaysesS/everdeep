package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BaseBoundaryTest {
    private final Cell center = new Cell(-10, 80, 25);
    private final Cell inside = offset(0, 0, -31);
    private final Cell outside = offset(0, 0, -33);
    private final Cell innerHalf = offset(32, 0, 0);
    private final Cell outerHalf = offset(33, 0, 0);
    private final Cell natural = offset(12, 0, 0);
    private final Cell unknown = offset(15, 0, 0);
    private final Map<Cell, String> blocks = new HashMap<>();
    private final Map<Cell, Integer> contents = new HashMap<>();
    private final Construction marks = new Construction();

    private final Map<Cell, Cell> partners = new HashMap<>();
    private final Map<Cell, Cell> heads = new HashMap<>();
    private Consumer<Cell> onStorageRemoved = part -> {};
    private Consumer<Cell> onRemove = part -> {};
    private final Construction.Demolition world = new Construction.Demolition() {
        @Override public String block(Cell part) { return blocks.get(part); }
        @Override public Cell chestPartner(Cell part) { return partners.get(part); }
        @Override public void makeSingle(Cell partner) { partners.remove(partner); }
        @Override public Cell extendedHead(Cell part) { return heads.get(part); }
        @Override public void clearOwnSlots(Cell part) {
            if (contents.remove(part) != null) onStorageRemoved.accept(part);
        }
        @Override public void removeWithoutDrops(Cell part) {
            assertFalse(heads.entrySet().stream().anyMatch(e -> e.getValue().equals(part) && blocks.containsKey(e.getKey())));
            partners.remove(part);
            blocks.remove(part);
            onRemove.accept(part);
        }
    };

    private Cell offset(int x, int y, int z) {
        return new Cell(center.x() + x, center.y() + y, center.z() + z);
    }

    private void chest(Cell part, int items) {
        blocks.put(part, "minecraft:chest");
        contents.put(part, items);
        marks.placed(part, blocks.get(part));
    }

    @Test
    void firstModelLosesOnlyTheMarkedInnerChestsAndTheirOwnSlots() {
        chest(inside, 5);
        chest(outside, 6);
        chest(innerHalf, 8);
        chest(outerHalf, 20);
        partners.put(innerHalf, outerHalf);
        partners.put(outerHalf, innerHalf);
        blocks.put(natural, "minecraft:stone");
        blocks.put(unknown, "minecraft:chest");
        contents.put(unknown, 7);
        var saved = new Construction(marks.snapshot());
        var siege = new Siege();
        var site = new Siege.Site() {
            @Override public boolean freeAndSupported(Cell pos) { return true; }
            @Override public boolean install(List<Cell> parts) {
                parts.forEach(p -> blocks.put(p, "everdeep:base_core"));
                return true;
            }
        };
        var target = new Siege.Target(center, offset(0, -1, 0));
        var builder = new ArrayList<Participant.Notice>();
        var miner = new ArrayList<Participant.Notice>();
        var one = new Participant(new UUID(0, 1), Siege.Dimension.OVERWORLD, true, false, builder::add);
        var two = new Participant(new UUID(0, 2), Siege.Dimension.MINING, true, false, miner::add);
        var team = List.of(one, two);
        assertEquals(Siege.Placement.PREVIEW, siege.placeCore(target, Siege.Dimension.OVERWORLD, false, null, site, team));
        assertEquals(32, Siege.BASE_RADIUS);
        assertEquals(Set.of(inside, innerHalf), saved.losses(center, blocks::get));
        assertEquals(Siege.Placement.PLACED, siege.placeCore(target, Siege.Dimension.OVERWORLD, true, target, site, team));
        siege.advance(siege.view().orElseThrow().ticksLeft(), team);
        siege.defenderDied(one.id());
        siege.defenderDied(two.id());
        var result = siege.finishBattle(team, blocks::remove, origin -> {
            assertEquals(target.center(), origin);
            saved.demolish(origin, world);
        });
        assertEquals(Siege.Outcome.DEFEAT, result);
        assertEquals(Siege.Stage.DEFEAT, builder.getLast().view().stage());
        assertEquals(target.center(), builder.getLast().view().center());
        assertEquals(builder, miner);
        assertEquals(Set.of(natural, unknown, outerHalf, outside), blocks.keySet());
        assertTrue(partners.isEmpty());
        assertEquals(Map.of(outerHalf, 20, outside, 6, unknown, 7), contents);
        assertEquals(Set.of(outerHalf, outside), saved.snapshot().keySet());
    }

    @Test
    void boneMealRestoringAnUnknownSaplingDoesNotConfirmPlacement() {
        String sapling = "minecraft:oak_sapling";
        blocks.put(unknown, sapling);
        // The feature temporarily removes and restores the sapling. Neither change places a block item.
        blocks.remove(unknown);
        marks.replaced(unknown);
        blocks.put(unknown, sapling);
        marks.replaced(unknown);
        var planted = new Construction.Placement(inside, "minecraft:air", sapling);
        blocks.put(inside, sapling);
        planted.confirm(marks, blocks.get(inside));
        new Construction(marks.snapshot()).demolish(center, world);
        assertEquals(Map.of(unknown, sapling), blocks);
    }

    @Test
    void placedPowderSnowIsRecognizedByTheRequestedBlockAfterReload() {
        String snow = "minecraft:powder_snow";
        var placement = new Construction.Placement(inside, "minecraft:air", snow);
        blocks.put(inside, snow);
        placement.confirm(marks, blocks.get(inside));
        var restored = new Construction(marks.snapshot());
        restored.demolish(center, world);
        assertFalse(blocks.containsKey(inside));
    }

    @Test
    void extendedHeadInsideTheSphereVanishesAfterItsMarkedPistonWithoutBreakingTheBaseForLoot() {
        var base = offset(31, 0, 0);
        var head = offset(30, 0, 0);
        blocks.put(base, "minecraft:piston");
        blocks.put(head, "minecraft:piston_head");
        marks.placed(base, blocks.get(base));
        heads.put(base, head);
        marks.demolish(center, world);
        assertTrue(blocks.isEmpty());
    }

    @Test
    void aMatchingNeighborOrAChangeOfChestStateDoesNotProvePlacement() {
        blocks.put(unknown, "minecraft:chest");
        blocks.put(natural, "minecraft:oak_log");
        new Construction.Placement(unknown, "minecraft:chest", "minecraft:chest").confirm(marks, blocks.get(unknown));
        new Construction.Placement(natural, "minecraft:air", "minecraft:oak_sapling").confirm(marks, blocks.get(natural));
        marks.demolish(center, world);
        assertEquals(Set.of(unknown, natural), blocks.keySet());
    }

    @Test
    void outsidePartsAndUnconfirmedPistonsArePreserved() {
        blocks.put(innerHalf, "minecraft:piston");
        blocks.put(outerHalf, "minecraft:piston_head");
        blocks.put(inside, "minecraft:piston");
        blocks.put(natural, "minecraft:piston_head");
        heads.put(innerHalf, outerHalf);
        heads.put(inside, natural);
        marks.placed(innerHalf, blocks.get(innerHalf));
        marks.demolish(center, world);
        assertEquals(Set.of(outerHalf, inside, natural), blocks.keySet());
    }

    @Test
    void removingAnInnerWireCannotPopAnUnsupportedOutsideWireInThePreviousChunk() {
        var origin = new Cell(47, 64, 0);
        var support = new Cell(15, 64, 0);
        var external = new Cell(15, 65, 0);
        var internal = new Cell(17, 65, 0);
        var next = new Construction();
        blocks.put(support, "minecraft:stone");
        blocks.put(external, "minecraft:redstone_wire");
        blocks.put(internal, "minecraft:redstone_wire");
        marks.placed(support, blocks.get(support));
        marks.placed(external, blocks.get(external));
        next.placed(internal, blocks.get(internal));
        var drops = new ArrayList<String>();
        onRemove = part -> {
            if (part.equals(internal) && next.allowRemovalCallback(part) && !blocks.containsKey(support)) {
                drops.add(blocks.remove(external));
            }
        };
        marks.demolish(origin, world);
        next.demolish(origin, world);
        assertEquals(Map.of(external, "minecraft:redstone_wire"), blocks);
        assertTrue(drops.isEmpty());
        assertTrue(next.allowRemovalCallback(internal));
    }

    @Test
    void removingAChestCannotCascadeThroughAnOutsideComparatorToTheAdjacentWire() {
        var origin = new Cell(39, 43, 0);
        var first = new Cell(15, 64, 0);
        var second = new Cell(15, 64, 1);
        var comparator = new Cell(15, 65, 0);
        var wire = new Cell(15, 65, 1);
        var chest = new Cell(16, 65, 0);
        var next = new Construction();
        blocks.put(first, "minecraft:stone");
        blocks.put(second, "minecraft:stone");
        blocks.put(comparator, "minecraft:comparator");
        blocks.put(wire, "minecraft:redstone_wire");
        blocks.forEach(marks::placed);
        blocks.put(chest, "minecraft:chest");
        contents.put(chest, 12);
        next.placed(chest, blocks.get(chest));
        var drops = new ArrayList<String>();
        onStorageRemoved = part -> {
            if (next.allowRemovalCallback(part) && !blocks.containsKey(first)) {
                drops.add(blocks.remove(comparator));
                if (!blocks.containsKey(second)) drops.add(blocks.remove(wire));
            }
        };
        marks.demolish(origin, world);
        next.demolish(origin, world);
        assertEquals(Set.of(comparator, wire), blocks.keySet());
        assertTrue(contents.isEmpty());
        assertTrue(drops.isEmpty());
        assertTrue(next.allowRemovalCallback(chest));
    }

    @Test
    void ordinaryRemovalCallbacksResumeAfterAnInterruptedWrite() {
        chest(inside, 1);
        onRemove = part -> {
            assertTrue(marks.allowRemovalCallback(outside));
            assertFalse(marks.allowRemovalCallback(part));
            throw new IllegalStateException("interrupted");
        };
        assertThrows(IllegalStateException.class, () -> marks.demolish(center, world));
        assertTrue(marks.allowRemovalCallback(inside));
    }

    @Test
    void threeDimensionalDistanceIncludesTheSurfaceButExcludesTheCubeCorners() {
        int radius = Siege.BASE_RADIUS;
        var top = offset(0, radius, 0);
        var bottom = offset(0, -radius, 0);
        var beyond = offset(0, radius, 1);
        var diagonal = offset(radius, radius, radius);
        for (var part : List.of(top, bottom, beyond, diagonal)) chest(part, 1);
        assertEquals(Set.of(top, bottom), marks.losses(center, blocks::get));
    }

    @Test
    void confirmedTransfersSurviveReloadAndAmbiguousReplacementsLoseTheirMark() {
        var block = "minecraft:sand";
        marks.placed(outside, block);
        var afterPush = offset(0, 0, -32);
        assertTrue(marks.push(outside, block, marks, afterPush));
        var saved = new Construction(marks.snapshot());
        assertEquals("", saved.falling(outside, block));
        var carried = saved.falling(afterPush, block);
        assertEquals(block, carried);
        saved.replaced(afterPush);
        var landed = offset(0, -1, -Siege.BASE_RADIUS + 1);
        saved.landed(landed, carried, "minecraft:gravel");
        assertTrue(saved.snapshot().isEmpty());
        saved.landed(landed, carried, block);
        assertEquals(Set.of(landed), new Construction(saved.snapshot()).losses(center, p -> block));
        saved.replaced(landed);
        assertTrue(saved.losses(center, p -> block).isEmpty());
        saved.placed(landed, block);
        assertTrue(saved.losses(center, p -> "minecraft:gravel").isEmpty());
        assertFalse(saved.push(landed, "minecraft:gravel", saved, outside));
        assertTrue(saved.snapshot().isEmpty());
    }
}
