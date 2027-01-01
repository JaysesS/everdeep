package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.network.CreativePickup;
import dev.jayse.everdeep.siege.Bag;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CreativePickupTest {
    private static final int HOTBAR = 36;
    private final List<CompoundTag> server = new ArrayList<>();
    private final List<CompoundTag> client = new ArrayList<>();
    private final List<CompoundTag> lastSlots = new ArrayList<>();
    private final List<CreativePickup<CompoundTag>> sent = new ArrayList<>();

    CreativePickupTest() {
        for (int i = 0; i < 46; i++) {
            server.add(new CompoundTag());
            client.add(new CompoundTag());
            lastSlots.add(new CompoundTag());
        }
    }

    private CompoundTag stack(String id, int count) {
        var stack = new CompoundTag();
        stack.putString("id", id);
        stack.putInt("count", count);
        return stack;
    }

    private void start(int slot, CompoundTag stack) {
        server.set(slot, stack.copy());
        client.set(slot, stack.copy());
        lastSlots.set(slot, stack.copy());
    }

    private boolean collect(BooleanSupplier pickup) {
        // On the blocks tab ordinary updates of slots 9–35 are ignored.
        boolean picked = BagPickup.collectAndSyncCreativeSlots(() -> server, CompoundTag::copy,
                CompoundTag::equals, pickup, sent::add);
        for (var packet : sent) packet.apply(client::set, lastSlots, CompoundTag::copy);
        return picked;
    }

    // The creative inventory sends changed slots only after applying the click.
    private void click(int slot, CompoundTag held) {
        client.set(slot, held);
        for (int i = 0; i < client.size(); i++) {
            if (!client.get(i).equals(lastSlots.get(i))) {
                lastSlots.set(i, client.get(i).copy());
                server.set(i, client.get(i).copy());
            }
        }
    }

    @Test
    void aSuccessfulGroundPickupMakesTheArtifactOrBagVisibleBeforeItCanBeDropped() {
        for (var cargo : List.of(Bag.Cargo.ARTIFACT, Bag.Cargo.STORAGE)) {
            var seen = new ArrayList<CompoundTag>();
            var ring = stack("everdeep:miner_ring", 1);
            var drop = cargo == Bag.Cargo.ARTIFACT ? ring : stack("everdeep:backpack", 1);
            if (cargo == Bag.Cargo.STORAGE) drop.put("minecraft:container", ring.copy());
            assertTrue(BagPickup.collectGear(cargo, () -> collect(() -> {
                server.set(HOTBAR, drop);
                return true;
            }), () -> seen.add(server.get(HOTBAR).copy())));
            assertEquals(drop, client.get(HOTBAR));
            click(HOTBAR, new CompoundTag());
            assertEquals(List.of(drop), seen);
            assertTrue(server.get(HOTBAR).isEmpty());
            assertFalse(BagPickup.collectGear(cargo, () -> false, () -> fail("refused pickup")));
        }
        assertTrue(BagPickup.collectGear(Bag.Cargo.MINERAL, () -> true, () -> fail("ordinary mineral")));
    }

    @Test
    void firstClickAfterChangingTabsMovesTheRemainderWithoutLeavingACopyAfterLogin() {
        for (int i = HOTBAR; i < HOTBAR + 9; i++) start(i, stack("minecraft:stone", 64));
        start(HOTBAR, stack("everdeep:miners_bag", 1));
        var diamond = stack("minecraft:diamond", 1);
        var remainder = stack("minecraft:diamond", 3);
        assertTrue(collect(() -> {
            server.get(HOTBAR).put("minecraft:container", diamond);
            server.set(9, remainder.copy());
            return true;
        }));
        var held = client.get(9);
        click(9, new CompoundTag());
        click(10, held);
        var restored = server.stream().map(CompoundTag::copy).toList();
        assertEquals(diamond, restored.get(HOTBAR).get("minecraft:container"));
        assertEquals(remainder, restored.get(10));
        assertTrue(restored.get(9).isEmpty());
        assertEquals(client, restored);
    }

    @Test
    void movingTheBagAfterLeavingTheBlocksTabKeepsTheDiamondAndTheOrdinaryRemainder() {
        start(9, stack("everdeep:miners_bag", 1));
        start(12, stack("minecraft:diamond", 1));
        var diamond = stack("minecraft:diamond", 1);
        var remainder = stack("minecraft:diamond", 3);
        assertTrue(collect(() -> {
            server.get(9).put("minecraft:container", diamond);
            server.set(12, remainder.copy());
            return true;
        }));
        var held = client.get(9);
        click(9, new CompoundTag());
        click(HOTBAR, held);
        assertTrue(server.get(9).isEmpty());
        assertEquals(diamond, server.get(HOTBAR).get("minecraft:container"));
        assertEquals(remainder, client.get(12));
        assertEquals(client, server);
        assertEquals(Set.of(9, 12), Set.copyOf(sent.stream().map(CreativePickup::slot).toList()));
    }

    @Test
    void changingTheStackInPlaceAfterPickupDoesNotChangeThePacketOrHideTheClick() {
        start(9, stack("minecraft:diamond", 1));
        assertTrue(collect(() -> {
            server.get(9).putInt("count", 3);
            return true;
        }));
        client.get(9).putInt("count", 2);
        click(9, client.get(9));
        click(10, stack("minecraft:diamond", 1));
        assertEquals(2, server.get(9).getInt("count"));
        assertEquals(1, server.get(10).getInt("count"));
        assertEquals(3, sent.getFirst().stack().getInt("count"));
    }

    @Test
    void aFullInventoryNeedsNoSlotUpdate() {
        assertFalse(collect(() -> false));
        assertTrue(sent.isEmpty());
    }
}
