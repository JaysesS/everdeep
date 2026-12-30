package dev.jayse.everdeep.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ObserverItemsTest {
    private CompoundTag stack(String item, int count) {
        var tag = new CompoundTag();
        tag.putString("id", "minecraft:" + item);
        tag.putInt("count", count);
        var components = new CompoundTag();
        components.putString("minecraft:custom_name", "\"From the mine\"");
        tag.put("components", components);
        return tag;
    }

    @Test
    void fullInventoryAndLogoutPreserveTheRemainderAcrossTwoVictories() {
        var player = new CompoundTag();
        ObserverItems.hold(player, stack("coal", 12));
        var inventory = new ArrayList<CompoundTag>();
        var loaded = player.copy();
        ObserverItems.deliver(loaded, item -> {
            assertEquals(stack("coal", 12), item);
            inventory.add(stack("coal", 5));
            return stack("coal", 7);
        });
        var next = loaded.copy();
        var pending = new ArrayList<CompoundTag>();
        ObserverItems.deliver(next, item -> {
            pending.add(item);
            return item;
        });
        assertEquals(List.of(stack("coal", 7)), pending);
        ObserverItems.hold(next, stack("iron_sword", 1));
        var restored = next.copy();
        ObserverItems.deliver(restored, item -> {
            inventory.add(item);
            return null;
        });
        assertEquals(List.of(stack("coal", 5), stack("coal", 7), stack("iron_sword", 1)), inventory);
        ObserverItems.deliver(restored.copy(), item -> fail("already returned"));
    }

    @Test
    void immediateLogoutAfterVictoryKeepsOneCopyInTheInventory() {
        var player = new CompoundTag();
        ObserverItems.hold(player, stack("iron_sword", 1));
        var inventory = new ArrayList<CompoundTag>();
        ObserverItems.deliver(player, item -> {
            inventory.add(item);
            return null;
        });
        var afterLogout = player.copy();
        ObserverItems.deliver(afterLogout, item -> fail("second login"));
        assertEquals(List.of(stack("iron_sword", 1)), inventory);
    }
}
