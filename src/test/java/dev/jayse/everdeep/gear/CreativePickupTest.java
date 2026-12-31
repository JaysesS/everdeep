package dev.jayse.everdeep.gear;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CreativePickupTest {
    private record Slot(int count, List<String> contents) {}

    private final List<Slot> server = new ArrayList<>(Collections.nCopies(41, new Slot(0, List.of())));
    private final List<Slot> client = new ArrayList<>(server);
    private final List<Integer> refreshed = new ArrayList<>();

    private void receive(int container, int slot) {
        // A creative category tab ignores ordinary updates to the main inventory.
        if (container != ClientboundContainerSetSlotPacket.PLAYER_INVENTORY) return;
        refreshed.add(slot);
        client.set(slot, server.get(slot));
    }

    private boolean collect(BooleanSupplier pickup) {
        return BagPickup.creative(server.size(), server::get, pickup, this::receive);
    }

    @Test
    void movingTheBagAfterLeavingTheBlocksTabKeepsTheDiamondAndTheOrdinaryRemainder() {
        var emptyBag = new Slot(1, List.of());
        server.set(9, emptyBag);
        client.set(9, emptyBag);
        var fullBag = new Slot(1, List.of("diamond"));
        var remainder = new Slot(3, List.of());
        assertTrue(collect(() -> {
            server.set(9, fullBag);
            server.set(12, remainder);
            return true;
        }));
        receive(0, 9);
        receive(0, 12);
        // The creative inventory sends the client's copy to the chosen hotbar slot.
        server.set(0, client.get(9));
        assertEquals(fullBag, server.getFirst());
        assertEquals(remainder, client.get(12));
        assertEquals(List.of(9, 12), refreshed);
    }

    @Test
    void aFullInventoryNeedsNoSlotUpdate() {
        assertFalse(collect(() -> false));
        assertTrue(refreshed.isEmpty());
    }
}
