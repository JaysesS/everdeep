package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Construction;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConstructionSaveTest {
    @Test
    void signedPositionsAndBlockIdentitySurviveChunkStorageBeforeAnyCoreExists() {
        var construction = new Construction();
        var part = new Cell(-24, -35, 18);
        construction.placed(part, "minecraft:chest");
        var saved = new ConstructionStorage();
        var restored = saved.read(null, saved.write(construction, null), null);
        assertTrue(restored.matches(part, "minecraft:chest"));
        assertEquals(Set.of(part), restored.losses(part, p -> "minecraft:chest"));
        assertTrue(restored.losses(part, p -> "minecraft:stone").isEmpty());
        restored.replaced(part);
        assertNull(saved.write(restored, null));
    }

    @Test
    void invalidCoordinatesAndConflictingEvidenceCannotDeleteAnUnknownBlock() {
        var saved = new ListTag();
        var malformed = new CompoundTag();
        malformed.putString("pos", "unknown");
        malformed.putString("block", "minecraft:chest");
        saved.add(malformed);
        var first = new CompoundTag();
        first.putLong("pos", 19);
        first.putString("block", "minecraft:stone");
        saved.add(first);
        var other = first.copy();
        other.putString("block", "minecraft:chest");
        saved.add(other);
        var marks = new ConstructionStorage().read(null, saved, null);
        assertTrue(marks.snapshot().isEmpty());
    }

    @Test
    void aPushAcrossChunksThenAFallAndReplacementLeaveNoStaleEvidence() {
        var storage = new ConstructionStorage();
        var origin = new Construction();
        var target = new Construction();
        var from = new Cell(-1, 82, 11);
        var pushed = new Cell(0, 82, 11);
        var landed = new Cell(0, 78, 11);
        var sand = "minecraft:sand";
        origin.placed(from, sand);
        origin = storage.read(null, storage.write(origin, null), null);
        assertTrue(origin.push(from, sand, target, pushed));
        assertNull(storage.write(origin, null));
        target = storage.read(null, storage.write(target, null), null);
        String carried = target.falling(pushed, sand);
        assertTrue(target.replaced(pushed));
        assertNull(storage.write(target, null));
        target.landed(landed, carried, sand);
        target = storage.read(null, storage.write(target, null), null);
        assertEquals(Set.of(landed), target.losses(landed, p -> sand));
        target.replaced(landed);
        assertNull(storage.write(target, null));
    }
}
