package dev.jayse.everdeep.network;

import dev.jayse.everdeep.network.StoragePackets.Update;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StoragePacketsTest {
    @Test
    void aLargeStockArrivesInBatchesAndOnlyChangedRowsAreSentAgain() {
        var token = new UUID(1, 2);
        var initial = new HashMap<String, BigInteger>();
        for (int i = 0; i < 2000; i++) initial.put("test:material_" + i, BigInteger.valueOf(i + 1));
        var client = new HashMap<String, BigInteger>();
        var packets = Update.changes(token, null, initial);
        assertTrue(packets.size() > 1);
        assertTrue(packets.getFirst().open());
        assertTrue(packets.stream().skip(1).noneMatch(Update::open));
        packets.forEach(packet -> packet.apply(client));
        assertEquals(initial, client);
        assertTrue(Update.changes(token, initial, initial).isEmpty());

        var changed = new HashMap<>(initial);
        changed.remove("test:material_9");
        changed.put("test:material_11", BigInteger.valueOf(7654321));
        var patch = Update.changes(token, initial, changed);
        assertEquals(1, patch.size());
        assertFalse(patch.getFirst().open());
        assertEquals(2, patch.getFirst().rows().size());
        patch.getFirst().apply(client);
        assertEquals(changed, client);
    }

    @Test
    void emptyStorageStillOpensAndClearsPreviousRows() {
        var packets = Update.changes(new UUID(2, 4), null, Map.of());
        assertEquals(1, packets.size());
        assertTrue(packets.getFirst().open());
        assertFalse(packets.getFirst().closed());
        var rows = new HashMap<>(Map.of("minecraft:stone", BigInteger.TEN));
        packets.getFirst().apply(rows);
        assertTrue(rows.isEmpty());
    }
}
