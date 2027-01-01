package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.Shop.Result.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ShopServerTest {
    private final Cell core = new Cell(0, 70, 0);
    private final Cell corner = new Cell(1, 70, 1);
    private final UUID token = new UUID(2, 1);
    private final List<Participant.Notice> updates = new ArrayList<>();
    private final Participant one = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
    private final Participant two = new Participant(new UUID(1, 2), Siege.Dimension.OVERWORLD, true, false, updates::add);
    private final List<Participant> team = List.of(one, two);
    private final List<Shop.Lot> given = new ArrayList<>();
    private final Shop.Inventory inventory = new Shop.Inventory() {
        public boolean fits(Shop.Order order) { return order.lot().count() <= 16; }
        public void give(Shop.Order order) { given.add(order.lot()); }
    };

    private SiegeData open() {
        var wave = Wave.announce(2, 2, core, ZOMBIES);
        var assets = new BaseAssets(12, Set.of(), Map.of());
        var view = new Siege.View(core, 1000, wave, 40, Siege.Stage.PREPARATION, Set.of(), Set.of(),
                0, Map.of(), WaveRewards.NONE, assets);
        var data = new SiegeData(new Siege(ZOMBIES, view));
        data.siege().offerRepair(one, corner, token, false).orElseThrow();
        return data;
    }

    @Test
    void firstModelChecksTheClickedPartAndSavesOnlyTheCompletePurchase() {
        var data = open();
        var watching = data.siege().offerRepair(two, core, two.id(), false).orElseThrow();
        var full = new Buy(token, 0, "minecraft:cobblestone");
        var buy = new Buy(token, 1, "minecraft:arrow");
        assertEquals(new Receipt(token, 0, NO_SPACE, 12),
                CoreRepairs.buy(data, one.id(), full, corner::equals, inventory, team));
        assertTrue(given.isEmpty());
        assertFalse(data.isDirty());
        assertEquals(new Receipt(token, 1, BOUGHT, 4),
                CoreRepairs.buy(data, one.id(), buy, corner::equals, inventory, team));
        assertTrue(data.isDirty());
        assertEquals(4, Menu.refresh(watching, updates.getLast().view()).coins());
        var restored = SiegeData.load(data.save(new CompoundTag(), null), ZOMBIES);
        assertEquals(4, restored.siege().view().orElseThrow().assets().coins());
        assertEquals(12, restored.siege().view().orElseThrow().assets().earned());
        assertEquals(new Receipt(token, 1, CLOSED, 4),
                CoreRepairs.buy(restored, one.id(), buy, ignored -> fail(), inventory, team));
        assertEquals(List.of(new Shop.Lot("minecraft:arrow", 16, 8)), given);
    }

    @Test
    void losingReachOrChangingDimensionVoidsTheMenuWithoutSpending() {
        var data = open();
        var buy = new Buy(token, 0, "minecraft:arrow");
        assertEquals(new Receipt(token, 0, NO_ACCESS, 12),
                CoreRepairs.buy(data, one.id(), buy, part -> false, inventory, team));
        assertTrue(data.siege().repairOffer(one.id()).isEmpty());
        assertTrue(given.isEmpty());
        assertFalse(data.isDirty());
    }
}
