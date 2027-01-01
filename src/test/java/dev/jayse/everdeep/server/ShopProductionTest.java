package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ShopProductionTest {
    private final Cell core = new Cell(0, 70, 0);
    private final List<Participant.Notice> left = new ArrayList<>();
    private final List<Participant.Notice> right = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, left::add);
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, right::add);
    private final List<Participant> team = List.of(one, two);

    @Test
    void personalAndMachineProductionUpdateBothOpenWindowsAndSurviveReload() {
        var wave = Wave.announce(1, 2, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var data = new SiegeData(siege);
        var mine = siege.offerRepair(one, core, one.id(), false).orElseThrow();
        var theirs = siege.offerRepair(two, core, two.id(), false).orElseThrow();
        var initial = Menu.from(theirs, siege.view().orElseThrow(), Mode.OPEN);
        ShopProduction.record(data, one.id(), "minecraft:raw_iron", () -> team);
        assertFalse(data.isDirty());
        assertTrue(right.isEmpty());
        ShopProduction.record(data, one.id(), "minecraft:crossbow", () -> team);
        assertTrue(data.isDirty());
        var first = Menu.refresh(theirs, right.getLast().view());
        assertEquals(Mode.UPDATE, first.mode());
        assertEquals(initial.token(), first.token());
        assertEquals("minecraft:crossbow", first.terms().goods().getLast().item());
        data.setDirty(false);
        ShopProduction.record(data, null, "minecraft:iron_ingot", () -> team);
        assertTrue(data.isDirty());
        var updated = Menu.refresh(mine, left.getLast().view()).terms();
        assertEquals(updated, Menu.refresh(theirs, right.getLast().view()).terms());
        assertEquals(initial.terms().goods().size() + 2, updated.goods().size());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        var saved = restored.siege().view().orElseThrow();
        assertEquals(Set.of("minecraft:crossbow", "minecraft:iron_ingot"), saved.assets().shop());
        assertEquals(updated.goods(), Shop.catalog(saved));
        assertEquals(0, saved.assets().coins());
        assertTrue(saved.assets().stock().isEmpty());
        ShopProduction.record(restored, two.id(), "minecraft:iron_ingot", () -> team);
        assertFalse(restored.isDirty());
        assertEquals(2, left.size());
        assertEquals(left, right);
    }

    @Test
    void skipsUnsupportedSavesBeforeReadingTheSiegeOrPlayers() {
        var unknown = new CompoundTag();
        unknown.putInt("format", Integer.MAX_VALUE);
        var data = SiegeData.load(unknown, ZOMBIES);
        assertFalse(data.readable());
        ShopProduction.record(data, one.id(), "minecraft:crossbow", () -> fail());
        assertEquals(unknown, data.save(new CompoundTag(), null));
    }
}
