package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Expeditions;
import dev.jayse.everdeep.siege.Siege;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MiningDeathTest {
    @Test
    void anOpenDeathScreenReleasesTheOldLevelOnlyAfterVanillaRemovesTheBody() {
        var id = new UUID(1, 2);
        var connected = new HashSet<UUID>();
        var siege = new SiegeData().siege();
        siege.restoreExpeditions(new Expeditions(0, 1, null, Map.of()));
        MiningWorlds.countMiner(connected, id, true, false, () -> fail("still in the mine"));
        assertFalse(siege.renewMine(connected, n -> fail()));

        MiningWorlds.countMiner(connected, id, true, true, () -> fail("still tracked in the mine"));
        assertFalse(siege.renewMine(connected, n -> fail()));
        var living = new HashSet<UUID>();
        MiningWorlds.countMiner(living, id, false, false, () -> fail("still alive"));
        assertFalse(siege.renewMine(living, n -> fail()));

        var afterRemoval = new HashSet<UUID>();
        var binding = new HashMap<>(Map.of(id, Siege.Dimension.MINING));
        MiningWorlds.countMiner(afterRemoval, id, true, true, () -> binding.put(id, Siege.Dimension.OVERWORLD));
        assertTrue(siege.renewMine(afterRemoval, n -> new Cell(0, 81, 0)));
        assertEquals(Siege.Dimension.OVERWORLD, binding.get(id));
        assertEquals(1, siege.expeditions().generation());
    }
}
